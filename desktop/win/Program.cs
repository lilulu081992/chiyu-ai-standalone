using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

namespace ChiyuConsole
{
    /// <summary>
    /// 齿语 AI 运营后台 · Windows 客户端
    /// 基于系统 WebView2 运行时，体积小、启动快，不打包浏览器内核。
    /// </summary>
    internal static class Program
    {
        [STAThread]
        private static void Main()
        {
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            Application.Run(new MainForm());
        }
    }

    internal static class AppConfig
    {
        public const string DefaultBaseUrl = "http://localhost:8088";

        public static string ConfigDir
        {
            get
            {
                string dir = Path.Combine(
                    Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData),
                    "ChiyuConsole");
                if (!Directory.Exists(dir))
                {
                    Directory.CreateDirectory(dir);
                }
                return dir;
            }
        }

        public static string ServerFile
        {
            get { return Path.Combine(ConfigDir, "server.txt"); }
        }

        public static string BaseUrl
        {
            get
            {
                try
                {
                    if (File.Exists(ServerFile))
                    {
                        string saved = File.ReadAllText(ServerFile).Trim();
                        if (saved.Length > 0)
                        {
                            return saved;
                        }
                    }
                }
                catch
                {
                }
                return DefaultBaseUrl;
            }
            set
            {
                try
                {
                    File.WriteAllText(ServerFile, value.Trim());
                }
                catch
                {
                }
            }
        }

        public static string ConsoleUrl(string baseUrl)
        {
            return baseUrl.TrimEnd('/') + "/console.html";
        }

        /// <summary>补全协议并校验，失败返回 null。</summary>
        public static string Normalize(string raw)
        {
            string v = (raw ?? string.Empty).Trim();
            if (v.Length == 0)
            {
                return null;
            }
            if (!v.StartsWith("http://", StringComparison.OrdinalIgnoreCase)
                && !v.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
            {
                v = "http://" + v;
            }
            Uri uri;
            if (!Uri.TryCreate(v, UriKind.Absolute, out uri))
            {
                return null;
            }
            if (uri.Scheme != "http" && uri.Scheme != "https")
            {
                return null;
            }
            string result = uri.GetLeftPart(UriPartial.Authority);
            string path = uri.AbsolutePath.TrimEnd('/');
            if (path.Length > 0 && !path.Equals("/console.html", StringComparison.OrdinalIgnoreCase))
            {
                result += path;
            }
            return result;
        }
    }

    internal sealed class MainForm : Form
    {
        private readonly WebView2 webView;
        private readonly Panel settingsPanel;
        private readonly Panel settingsCard;
        private TextBox addressBox;
        private Label hintLabel;
        private Label statusLabel;
        private bool webViewReady;

        public MainForm()
        {
            Text = "齿语 AI · 运营后台";
            Width = 1280;
            Height = 820;
            MinimumSize = new Size(960, 620);
            StartPosition = FormStartPosition.CenterScreen;
            BackColor = Color.White;
            Font = new Font("Microsoft YaHei UI", 9F);
            try
            {
                Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
            }
            catch
            {
            }

            MenuStrip menu = BuildMenu();
            Controls.Add(menu);

            webView = new WebView2();
            webView.Dock = DockStyle.Fill;
            webView.DefaultBackgroundColor = Color.White;
            Controls.Add(webView);

            settingsPanel = new Panel();
            settingsPanel.Dock = DockStyle.Fill;
            settingsPanel.BackColor = Color.FromArgb(246, 249, 250);
            settingsPanel.Visible = false;
            Controls.Add(settingsPanel);

            settingsCard = new Panel();
            settingsCard.Width = 520;
            settingsCard.Height = 316;
            settingsCard.BackColor = Color.White;
            settingsPanel.Controls.Add(settingsCard);

            BuildSettingsCard();

            settingsPanel.Resize += delegate { CenterCard(); };
            Load += OnFormLoad;
        }

        private MenuStrip BuildMenu()
        {
            MenuStrip menu = new MenuStrip();
            menu.BackColor = Color.White;

            ToolStripMenuItem file = new ToolStripMenuItem("文件(&F)");
            file.DropDownItems.Add("重新加载(&R)    F5", null, delegate { Reload(); });
            file.DropDownItems.Add("设置服务器地址(&S)", null, delegate { ShowSettings(""); });
            file.DropDownItems.Add(new ToolStripSeparator());
            file.DropDownItems.Add("退出(&X)", null, delegate { Close(); });

            ToolStripMenuItem help = new ToolStripMenuItem("帮助(&H)");
            help.DropDownItems.Add("在浏览器中打开(&B)", null, delegate { OpenInBrowser(); });
            help.DropDownItems.Add("关于(&A)", null, delegate { ShowAbout(); });

            menu.Items.Add(file);
            menu.Items.Add(help);
            MainMenuStrip = menu;
            return menu;
        }

        private void BuildSettingsCard()
        {
            Label logo = new Label();
            logo.Text = "齿";
            logo.Font = new Font("Microsoft YaHei UI", 26F, FontStyle.Bold);
            logo.ForeColor = Color.White;
            logo.BackColor = Color.FromArgb(13, 148, 136);
            logo.TextAlign = ContentAlignment.MiddleCenter;
            logo.SetBounds(230, 28, 60, 60);
            settingsCard.Controls.Add(logo);

            Label title = new Label();
            title.Text = "连接诊所服务器";
            title.Font = new Font("Microsoft YaHei UI", 14F, FontStyle.Bold);
            title.TextAlign = ContentAlignment.MiddleCenter;
            title.SetBounds(0, 96, 520, 28);
            settingsCard.Controls.Add(title);

            Label sub = new Label();
            sub.Text = "客户端与服务器装在同一台电脑时，保持默认地址即可";
            sub.ForeColor = Color.FromArgb(100, 116, 139);
            sub.TextAlign = ContentAlignment.MiddleCenter;
            sub.SetBounds(0, 126, 520, 22);
            settingsCard.Controls.Add(sub);

            addressBox = new TextBox();
            addressBox.Font = new Font("Microsoft YaHei UI", 11F);
            addressBox.SetBounds(60, 164, 400, 32);
            addressBox.Text = AppConfig.BaseUrl;
            settingsCard.Controls.Add(addressBox);

            hintLabel = new Label();
            hintLabel.ForeColor = Color.FromArgb(220, 38, 38);
            hintLabel.TextAlign = ContentAlignment.MiddleLeft;
            hintLabel.SetBounds(60, 200, 400, 20);
            settingsCard.Controls.Add(hintLabel);

            Button save = new Button();
            save.Text = "保存并进入";
            save.Font = new Font("Microsoft YaHei UI", 10F, FontStyle.Bold);
            save.ForeColor = Color.White;
            save.BackColor = Color.FromArgb(13, 148, 136);
            save.FlatStyle = FlatStyle.Flat;
            save.FlatAppearance.BorderSize = 0;
            save.SetBounds(60, 226, 196, 38);
            save.Click += OnSaveClick;
            settingsCard.Controls.Add(save);

            Button browser = new Button();
            browser.Text = "用浏览器打开";
            browser.Font = new Font("Microsoft YaHei UI", 10F);
            browser.FlatStyle = FlatStyle.Flat;
            browser.SetBounds(264, 226, 196, 38);
            browser.Click += delegate { OpenInBrowser(); };
            settingsCard.Controls.Add(browser);

            statusLabel = new Label();
            statusLabel.ForeColor = Color.FromArgb(148, 163, 184);
            statusLabel.TextAlign = ContentAlignment.MiddleCenter;
            statusLabel.SetBounds(0, 274, 520, 22);
            statusLabel.Text = "提示：服务器地址形如 http://192.168.1.100:8088";
            settingsCard.Controls.Add(statusLabel);
        }

        private async void OnFormLoad(object sender, EventArgs e)
        {
            CenterCard();
            string userDataFolder = Path.Combine(AppConfig.ConfigDir, "WebView2");
            try
            {
                CoreWebView2Environment env =
                    await CoreWebView2Environment.CreateAsync(null, userDataFolder, null);
                await webView.EnsureCoreWebView2Async(env);

                webView.CoreWebView2.Settings.AreDevToolsEnabled = false;
                webView.CoreWebView2.Settings.IsStatusBarEnabled = false;
                webView.CoreWebView2.NewWindowRequested += OnNewWindow;
                webView.NavigationCompleted += OnNavigationCompleted;
                webViewReady = true;
                NavigateTo(AppConfig.BaseUrl);
            }
            catch (Exception ex)
            {
                MessageBox.Show(
                    "WebView2 运行时初始化失败：\n" + ex.Message +
                    "\n\n请安装 Microsoft Edge WebView2 Runtime 后重试：\nhttps://go.microsoft.com/fwlink/p/?LinkId=2124703",
                    "齿语 AI",
                    MessageBoxButtons.OK,
                    MessageBoxIcon.Error);
            }
        }

        private void OnNewWindow(object sender, CoreWebView2NewWindowRequestedEventArgs e)
        {
            e.Handled = true;
            try
            {
                Process.Start(e.Uri);
            }
            catch
            {
            }
        }

        private void OnNavigationCompleted(object sender, CoreWebView2NavigationCompletedEventArgs e)
        {
            if (!e.IsSuccess)
            {
                ShowSettings("连不上 " + AppConfig.BaseUrl + "，请确认服务已启动或改填服务器地址");
            }
        }

        private void NavigateTo(string baseUrl)
        {
            if (!webViewReady)
            {
                return;
            }
            HideSettings();
            try
            {
                webView.CoreWebView2.Navigate(AppConfig.ConsoleUrl(baseUrl));
            }
            catch
            {
            }
        }

        private void OnSaveClick(object sender, EventArgs e)
        {
            string normalized = AppConfig.Normalize(addressBox.Text);
            if (normalized == null)
            {
                hintLabel.Text = "地址格式不正确，例如 http://192.168.1.100:8088";
                return;
            }
            hintLabel.Text = "";
            AppConfig.BaseUrl = normalized;
            addressBox.Text = normalized;
            NavigateTo(normalized);
        }

        private void Reload()
        {
            if (webViewReady && webView.CoreWebView2 != null)
            {
                if (settingsPanel.Visible)
                {
                    NavigateTo(AppConfig.BaseUrl);
                }
                else
                {
                    webView.CoreWebView2.Reload();
                }
            }
        }

        private void OpenInBrowser()
        {
            string candidate = AppConfig.Normalize(addressBox.Text);
            string url = AppConfig.ConsoleUrl(candidate == null ? AppConfig.BaseUrl : candidate);
            try
            {
                Process.Start(url);
            }
            catch (Exception ex)
            {
                MessageBox.Show("无法打开浏览器：" + ex.Message, "齿语 AI");
            }
        }

        private void ShowSettings(string hint)
        {
            hintLabel.Text = hint ?? "";
            addressBox.Text = AppConfig.BaseUrl;
            settingsPanel.Visible = true;
            webView.Visible = false;
            settingsPanel.BringToFront();
            CenterCard();
            addressBox.Focus();
            addressBox.SelectAll();
        }

        private void HideSettings()
        {
            settingsPanel.Visible = false;
            webView.Visible = true;
        }

        private void CenterCard()
        {
            if (settingsCard == null || settingsPanel == null)
            {
                return;
            }
            int x = (settingsPanel.ClientSize.Width - settingsCard.Width) / 2;
            int y = (settingsPanel.ClientSize.Height - settingsCard.Height) / 2;
            if (x < 0) { x = 0; }
            if (y < 0) { y = 0; }
            settingsCard.Location = new Point(x, y);
        }

        private void ShowAbout()
        {
            MessageBox.Show(
                "齿语 AI · 口腔门诊管理系统\n运营后台 Windows 客户端 1.0.0\n\n" +
                "当前服务器：" + AppConfig.BaseUrl + "\n\n" +
                "开源协议：AGPL-3.0\n数据保存在你自己的服务器上",
                "关于",
                MessageBoxButtons.OK,
                MessageBoxIcon.Information);
        }

        protected override bool ProcessCmdKey(ref Message msg, Keys keyData)
        {
            if (keyData == Keys.F5)
            {
                Reload();
                return true;
            }
            return base.ProcessCmdKey(ref msg, keyData);
        }
    }
}
