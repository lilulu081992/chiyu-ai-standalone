using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

namespace ChiyuConsole
{
    /// <summary>
    /// 齿语 AI · 单机版桌面客户端
    /// 自带 Java 运行时与后端，双击即用：启动内置服务 → 等服务就绪 → 内嵌窗口打开 → 关闭时自动停服务。
    /// 数据保存在 %LOCALAPPDATA%\ChiyuConsole\data，程序升级不会动它。
    /// </summary>
    internal static class Program
    {
        [STAThread]
        private static void Main()
        {
            bool created;
            using (Mutex single = new Mutex(true, "ChiyuConsoleStandalone_v1", out created))
            {
                if (!created)
                {
                    MessageBox.Show("齿语 AI 已经在运行了，请查看任务栏。", "齿语 AI",
                        MessageBoxButtons.OK, MessageBoxIcon.Information);
                    return;
                }
                Application.EnableVisualStyles();
                Application.SetCompatibleTextRenderingDefault(false);
                Application.Run(new MainForm());
            }
        }
    }

    internal sealed class MainForm : Form
    {
        private const string HealthPath = "/api/v1/public/health";
        private const string ConsolePath = "/console.html";

        private readonly WebView2 webView;
        private readonly Panel splash;
        private readonly Label splashTitle;
        private readonly Label splashHint;
        private readonly Panel errorPanel;
        private readonly TextBox errorText;
        private readonly System.Windows.Forms.Timer pollTimer;

        private Process backend;
        private int port = 18088;
        private string baseUrl;
        private string appDir;
        private string dataDir;
        private int waitedSeconds;
        private bool ready;
        private readonly object logLock = new object();

        public MainForm()
        {
            Text = "齿语 AI · 口腔门诊管理系统";
            Width = 1360;
            Height = 860;
            MinimumSize = new Size(1024, 680);
            StartPosition = FormStartPosition.CenterScreen;
            BackColor = Color.White;
            Font = new Font("Microsoft YaHei UI", 9F);
            try { Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath); } catch { }

            MenuStrip menu = BuildMenu();
            Controls.Add(menu);

            webView = new WebView2();
            webView.Dock = DockStyle.Fill;
            webView.DefaultBackgroundColor = Color.White;
            webView.Visible = false;
            Controls.Add(webView);

            splash = new Panel();
            splash.Dock = DockStyle.Fill;
            splash.BackColor = Color.FromArgb(246, 249, 250);
            Controls.Add(splash);

            Panel logo = new Panel();
            logo.BackColor = Color.FromArgb(13, 148, 136);
            logo.SetBounds(0, 0, 72, 72);
            splash.Controls.Add(logo);

            Label glyph = new Label();
            glyph.Text = "齿";
            glyph.Font = new Font("Microsoft YaHei UI", 34F, FontStyle.Bold);
            glyph.ForeColor = Color.White;
            glyph.TextAlign = ContentAlignment.MiddleCenter;
            glyph.Dock = DockStyle.Fill;
            logo.Controls.Add(glyph);

            splashTitle = new Label();
            splashTitle.Text = "正在启动诊所系统…";
            splashTitle.Font = new Font("Microsoft YaHei UI", 15F, FontStyle.Bold);
            splashTitle.AutoSize = false;
            splashTitle.TextAlign = ContentAlignment.MiddleLeft;
            splash.Controls.Add(splashTitle);

            splashHint = new Label();
            splashHint.ForeColor = Color.FromArgb(100, 116, 139);
            splashHint.Text = "首次启动需要初始化数据库，大约 1 分钟；之后每次约 20 秒。";
            splash.Controls.Add(splashHint);

            splash.Resize += delegate { LayoutSplash(logo); };

            errorPanel = new Panel();
            errorPanel.Dock = DockStyle.Fill;
            errorPanel.BackColor = Color.FromArgb(254, 242, 242);
            errorPanel.Visible = false;
            Controls.Add(errorPanel);

            errorText = new TextBox();
            errorText.Multiline = true;
            errorText.ScrollBars = ScrollBars.Both;
            errorText.ReadOnly = true;
            errorText.Font = new Font("Consolas", 9F);
            errorText.BackColor = Color.White;
            errorText.SetBounds(40, 90, 900, 520);
            errorPanel.Controls.Add(errorText);

            Button retry = new Button();
            retry.Text = "重新启动服务";
            retry.SetBounds(40, 42, 140, 34);
            retry.Click += delegate { RestartBackend(); };
            errorPanel.Controls.Add(retry);

            Button openLog = new Button();
            openLog.Text = "打开日志目录";
            openLog.SetBounds(192, 42, 140, 34);
            openLog.Click += delegate { OpenFolder(Path.Combine(dataDir, "logs")); };
            errorPanel.Controls.Add(openLog);

            pollTimer = new System.Windows.Forms.Timer();
            pollTimer.Interval = 1000;
            pollTimer.Tick += OnPoll;

            Load += OnFormLoad;
            FormClosing += OnFormClosing;
        }

        private MenuStrip BuildMenu()
        {
            MenuStrip menu = new MenuStrip();
            menu.BackColor = Color.White;

            ToolStripMenuItem file = new ToolStripMenuItem("文件(&F)");
            file.DropDownItems.Add("重新加载页面(&R)    F5", null, delegate { ReloadPage(); });
            file.DropDownItems.Add("重启服务(&S)", null, delegate { RestartBackend(); });
            file.DropDownItems.Add(new ToolStripSeparator());
            file.DropDownItems.Add("退出(&X)", null, delegate { Close(); });

            ToolStripMenuItem tools = new ToolStripMenuItem("工具(&T)");
            tools.DropDownItems.Add("打开数据目录(&D)", null, delegate { OpenFolder(dataDir); });
            tools.DropDownItems.Add("打开日志目录(&L)", null, delegate { OpenFolder(Path.Combine(dataDir, "logs")); });
            tools.DropDownItems.Add("在浏览器中打开(&B)", null, delegate
            {
                if (ready && baseUrl != null) { try { Process.Start(baseUrl + ConsolePath); } catch { } }
            });

            ToolStripMenuItem help = new ToolStripMenuItem("帮助(&H)");
            help.DropDownItems.Add("关于(&A)", null, delegate { ShowAbout(); });

            menu.Items.Add(file);
            menu.Items.Add(tools);
            menu.Items.Add(help);
            MainMenuStrip = menu;
            return menu;
        }

        private void LayoutSplash(Panel logo)
        {
            int cx = splash.ClientSize.Width / 2;
            int cy = splash.ClientSize.Height / 2;
            logo.Location = new Point(cx - 36, cy - 105);
            splashTitle.SetBounds(cx - 260, cy - 18, 520, 34);
            splashTitle.TextAlign = ContentAlignment.MiddleCenter;
            splashHint.SetBounds(cx - 260, cy + 22, 520, 24);
            splashHint.TextAlign = ContentAlignment.MiddleCenter;
        }

        private void OnFormLoad(object sender, EventArgs e)
        {
            appDir = Path.GetDirectoryName(Application.ExecutablePath);
            dataDir = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "ChiyuConsole", "data");
            Directory.CreateDirectory(dataDir);
            Directory.CreateDirectory(Path.Combine(dataDir, "logs"));
            Directory.CreateDirectory(Path.Combine(dataDir, "uploads"));
            StartBackend();
        }

        private void StartBackend()
        {
            ready = false;
            waitedSeconds = 0;
            webView.Visible = false;
            errorPanel.Visible = false;
            splash.Visible = true;
            splash.BringToFront();
            splashTitle.Text = "正在启动诊所系统…";
            splashHint.Text = "首次启动需要初始化数据库，大约 1 分钟；之后每次约 20 秒。";

            string javaExe = Path.Combine(appDir, "runtime", "bin", "java.exe");
            string jar = Path.Combine(appDir, "app", "chiyu-admin.jar");

            if (!File.Exists(javaExe))
            {
                ShowError("找不到内置运行时：\n" + javaExe + "\n\n安装包可能不完整，请重新下载。");
                return;
            }
            if (!File.Exists(jar))
            {
                ShowError("找不到程序文件：\n" + jar + "\n\n安装包可能不完整，请重新下载。");
                return;
            }

            port = FindFreePort(18088);
            baseUrl = "http://127.0.0.1:" + port;

            bool firstRun = !File.Exists(Path.Combine(dataDir, "db", "chiyu.mv.db"));
            string secret = EnsureSecret("secret.txt");
            // 门店大模型 Key 的 AES 主密钥。必须与 JWT 密钥分开：它一旦变了，
            // 库里已存的 Key 就解不开（会被标记为失效），所以单独一个文件持久化。
            string llmSecret = EnsureSecret("llm-secret.txt");

            ProcessStartInfo psi = new ProcessStartInfo();
            psi.FileName = javaExe;
            psi.Arguments =
                "-Xms256m -Xmx640m -Xss512k -XX:+UseSerialGC -XX:MaxMetaspaceSize=256m " +
                "-Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai " +
                "-jar \"" + jar + "\" " +
                "--spring.profiles.active=standalone " +
                "--server.port=" + port;
            psi.WorkingDirectory = appDir;
            psi.UseShellExecute = false;
            psi.CreateNoWindow = true;
            psi.RedirectStandardOutput = true;
            psi.RedirectStandardError = true;
            psi.EnvironmentVariables["CHIYU_DATA_DIR"] = dataDir;
            psi.EnvironmentVariables["CHIYU_STORAGE_ROOT"] = Path.Combine(dataDir, "uploads");
            psi.EnvironmentVariables["LOG_DIR"] = Path.Combine(dataDir, "logs");
            psi.EnvironmentVariables["CHIYU_JWT_SECRET"] = secret;
            psi.EnvironmentVariables["CHIYU_LLM_KEY_SECRET"] = llmSecret;
            psi.EnvironmentVariables["CHIYU_PRIVATE_TENANT_ID"] = "1001";
            psi.EnvironmentVariables["CHIYU_SQL_INIT"] = firstRun ? "always" : "never";

            if (firstRun)
            {
                splashHint.Text = "首次启动：正在建表并写入初始数据，请稍候（约 1 分钟）…";
            }

            try
            {
                backend = new Process();
                backend.StartInfo = psi;
                backend.OutputDataReceived += OnBackendOutput;
                backend.ErrorDataReceived += OnBackendOutput;
                backend.EnableRaisingEvents = true;
                backend.Start();
                backend.BeginOutputReadLine();
                backend.BeginErrorReadLine();
            }
            catch (Exception ex)
            {
                ShowError("启动内置服务失败：" + ex.Message);
                return;
            }

            pollTimer.Start();
        }

        private void OnBackendOutput(object sender, DataReceivedEventArgs e)
        {
            if (e.Data == null)
            {
                return;
            }
            try
            {
                lock (logLock)
                {
                    File.AppendAllText(Path.Combine(dataDir, "logs", "launcher.log"),
                        DateTime.Now.ToString("HH:mm:ss") + " " + e.Data + Environment.NewLine,
                        Encoding.UTF8);
                }
            }
            catch
            {
            }
        }

        private void OnPoll(object sender, EventArgs e)
        {
            waitedSeconds++;

            if (backend != null && backend.HasExited)
            {
                pollTimer.Stop();
                ShowError("内置服务意外退出（代码 " + backend.ExitCode + "）。\n\n" +
                          ReadLogTail(40));
                return;
            }

            if (HttpOk(baseUrl + HealthPath))
            {
                pollTimer.Stop();
                ready = true;
                splashTitle.Text = "启动完成，正在打开界面…";
                LoadConsole();
                return;
            }

            if (waitedSeconds > 180)
            {
                pollTimer.Stop();
                ShowError("等待服务就绪超过 3 分钟仍未成功。\n\n" + ReadLogTail(40));
                return;
            }

            if (waitedSeconds % 5 == 0 && splashHint.Text.IndexOf("已等待") < 0)
            {
                splashHint.Text = "已等待 " + waitedSeconds + " 秒，首次启动初始化数据库会慢一些…";
            }
        }

        private async void LoadConsole()
        {
            try
            {
                string userData = Path.Combine(dataDir, "webview2");
                // 每次启动清一次 HTTP 缓存：单机版的静态资源靠 console.html 里的 ?v= 手工维护版本号，
                // 一旦改了样式却忘了改版本号，WebView2 会一直复用旧 CSS，用户看到的就是「界面没更新」。
                // 本地服务读盘很快，这点代价可以忽略；只清缓存目录，不动登录态。
                ClearWebviewCache(userData);
                CoreWebView2Environment env = await CoreWebView2Environment.CreateAsync(null, userData, null);
                await webView.EnsureCoreWebView2Async(env);
                webView.CoreWebView2.Settings.AreDevToolsEnabled = false;
                webView.CoreWebView2.Settings.IsStatusBarEnabled = false;
                webView.CoreWebView2.NewWindowRequested += delegate(object s, CoreWebView2NewWindowRequestedEventArgs a)
                {
                    a.Handled = true;
                    try { Process.Start(a.Uri); } catch { }
                };
                webView.Visible = true;
                webView.BringToFront();
                splash.Visible = false;
                webView.CoreWebView2.Navigate(baseUrl + ConsolePath);
            }
            catch (Exception ex)
            {
                ShowError("内嵌浏览器初始化失败：" + ex.Message +
                          "\n\n请安装 Microsoft Edge WebView2 Runtime 后重试。");
            }
        }

        /// <summary>
        /// 清掉 WebView2 的资源缓存目录。
        /// 只删 Cache / Code Cache / GPUCache，保留 Cookie 与 LocalStorage，
        /// 这样不会把用户登录态清掉；删不掉时静默跳过（进程异常退出可能留下文件锁）。
        /// </summary>
        private void ClearWebviewCache(string userData)
        {
            string[] caches = new string[]
            {
                Path.Combine(userData, "EBWebView", "Default", "Cache"),
                Path.Combine(userData, "EBWebView", "Default", "Code Cache"),
                Path.Combine(userData, "EBWebView", "Default", "GPUCache")
            };
            foreach (string dir in caches)
            {
                try
                {
                    if (Directory.Exists(dir))
                    {
                        Directory.Delete(dir, true);
                    }
                }
                catch
                {
                    // 删不掉就下次再说，不能让缓存清理影响启动
                }
            }
        }

        private void RestartBackend()
        {
            pollTimer.Stop();
            KillBackend();
            StartBackend();
        }

        private void ReloadPage()
        {
            if (ready && webView.CoreWebView2 != null)
            {
                webView.CoreWebView2.Reload();
            }
        }

        private void ShowError(string message)
        {
            errorText.Text = message;
            errorPanel.Visible = true;
            errorPanel.BringToFront();
            splash.Visible = false;
            webView.Visible = false;
            splashTitle.Text = "启动失败";
        }

        private string ReadLogTail(int lines)
        {
            try
            {
                string path = Path.Combine(dataDir, "logs", "launcher.log");
                if (!File.Exists(path))
                {
                    return "（暂无日志）";
                }
                string[] all = File.ReadAllLines(path);
                int start = all.Length > lines ? all.Length - lines : 0;
                StringBuilder sb = new StringBuilder();
                for (int i = start; i < all.Length; i++)
                {
                    sb.AppendLine(all[i]);
                }
                return sb.ToString();
            }
            catch
            {
                return "（读取日志失败）";
            }
        }

        private string EnsureSecret(string fileName)
        {
            string path = Path.Combine(dataDir, fileName);
            try
            {
                if (File.Exists(path))
                {
                    string saved = File.ReadAllText(path).Trim();
                    if (saved.Length >= 32)
                    {
                        return saved;
                    }
                }
                byte[] raw = new byte[48];
                using (RandomNumberGenerator rng = RandomNumberGenerator.Create())
                {
                    rng.GetBytes(raw);
                }
                string secret = Convert.ToBase64String(raw);
                File.WriteAllText(path, secret);
                return secret;
            }
            catch
            {
                return "chiyu-standalone-fallback-secret-please-replace-2026";
            }
        }

        private static int FindFreePort(int start)
        {
            for (int p = start; p < start + 20; p++)
            {
                try
                {
                    TcpListener probe = new TcpListener(IPAddress.Loopback, p);
                    probe.Start();
                    probe.Stop();
                    return p;
                }
                catch
                {
                }
            }
            return start;
        }

        private static bool HttpOk(string url)
        {
            try
            {
                HttpWebRequest req = (HttpWebRequest)WebRequest.Create(url);
                req.Timeout = 2000;
                req.ReadWriteTimeout = 2000;
                req.Method = "GET";
                using (HttpWebResponse resp = (HttpWebResponse)req.GetResponse())
                {
                    if (resp.StatusCode != HttpStatusCode.OK)
                    {
                        return false;
                    }
                    using (StreamReader reader = new StreamReader(resp.GetResponseStream()))
                    {
                        string body = reader.ReadToEnd();
                        return body.IndexOf("\"db\":\"UP\"", StringComparison.OrdinalIgnoreCase) >= 0
                            || body.IndexOf("\"status\":\"UP\"", StringComparison.OrdinalIgnoreCase) >= 0;
                    }
                }
            }
            catch
            {
                return false;
            }
        }

        private void KillBackend()
        {
            try
            {
                if (backend != null && !backend.HasExited)
                {
                    ProcessStartInfo kill = new ProcessStartInfo("taskkill",
                        "/PID " + backend.Id + " /T /F");
                    kill.UseShellExecute = false;
                    kill.CreateNoWindow = true;
                    kill.RedirectStandardOutput = true;
                    kill.RedirectStandardError = true;
                    Process.Start(kill).WaitForExit(8000);
                }
            }
            catch
            {
            }
        }

        private void OpenFolder(string dir)
        {
            try
            {
                Directory.CreateDirectory(dir);
                Process.Start("explorer.exe", "\"" + dir + "\"");
            }
            catch
            {
            }
        }

        private void OnFormClosing(object sender, FormClosingEventArgs e)
        {
            pollTimer.Stop();
            KillBackend();
        }

        private void ShowAbout()
        {
            MessageBox.Show(
                "齿语 AI · 口腔门诊管理系统\n单机版 1.0.0\n\n" +
                "本程序自带 Java 运行时与数据库，所有数据保存在：\n" + dataDir + "\n\n" +
                "开源协议：AGPL-3.0",
                "关于", MessageBoxButtons.OK, MessageBoxIcon.Information);
        }

        protected override bool ProcessCmdKey(ref Message msg, Keys keyData)
        {
            if (keyData == Keys.F5)
            {
                ReloadPage();
                return true;
            }
            return base.ProcessCmdKey(ref msg, keyData);
        }
    }
}
