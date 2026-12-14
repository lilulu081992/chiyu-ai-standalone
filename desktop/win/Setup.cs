using System;
using System.Diagnostics;
using System.IO;
using System.Reflection;
using System.Windows.Forms;

namespace ChiyuSetup
{
    /// <summary>
    /// 齿语 AI 运营后台 · Windows 安装器
    /// 单文件 exe，内含主程序与 WebView2 托管 DLL。
    /// 安装到 %LOCALAPPDATA%\ChiyuConsole\app，创建桌面与开始菜单快捷方式。
    /// 参数：/s 静默安装（不启动主程序），/u 卸载。
    /// </summary>
    internal static class Setup
    {
        private const string AppName = "齿语 AI 运营后台";
        private const string ExeName = "ChiyuConsole.exe";

        private static readonly string[] Payload =
        {
            "ChiyuConsole.exe",
            "Microsoft.Web.WebView2.Core.dll",
            "Microsoft.Web.WebView2.WinForms.dll",
            "WebView2Loader.dll"
        };

        [STAThread]
        private static int Main(string[] args)
        {
            bool silent = false;
            bool uninstall = false;
            foreach (string a in args)
            {
                string v = a.Trim().ToLowerInvariant();
                if (v == "/s" || v == "-s" || v == "--silent") { silent = true; }
                if (v == "/u" || v == "-u" || v == "--uninstall") { uninstall = true; }
            }

            string root = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "ChiyuConsole");
            string appDir = Path.Combine(root, "app");

            if (uninstall)
            {
                return DoUninstall(root, appDir, silent);
            }

            try
            {
                if (!silent)
                {
                    DialogResult r = MessageBox.Show(
                        "即将安装「" + AppName + "」\n\n" +
                        "安装位置：" + appDir + "\n" +
                        "占用空间：约 1 MB\n\n" +
                        "说明：客户端使用系统自带的 WebView2 运行时，不额外捆绑浏览器内核。",
                        AppName + " · 安装",
                        MessageBoxButtons.OKCancel,
                        MessageBoxIcon.Information);
                    if (r != DialogResult.OK)
                    {
                        return 1;
                    }
                }

                if (!Directory.Exists(appDir))
                {
                    Directory.CreateDirectory(appDir);
                }

                Assembly asm = Assembly.GetExecutingAssembly();
                foreach (string name in Payload)
                {
                    using (Stream src = asm.GetManifestResourceStream(name))
                    {
                        if (src == null)
                        {
                            throw new InvalidOperationException("安装包缺少文件：" + name);
                        }
                        string dest = Path.Combine(appDir, name);
                        using (FileStream fs = new FileStream(dest, FileMode.Create, FileAccess.Write))
                        {
                            byte[] buffer = new byte[81920];
                            int read;
                            while ((read = src.Read(buffer, 0, buffer.Length)) > 0)
                            {
                                fs.Write(buffer, 0, read);
                            }
                        }
                    }
                }

                WriteUninstaller(root, appDir);

                string exePath = Path.Combine(appDir, ExeName);
                CreateShortcut(Path.Combine(
                    Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory),
                    AppName + ".lnk"), exePath);

                string programs = Environment.GetFolderPath(Environment.SpecialFolder.Programs);
                CreateShortcut(Path.Combine(programs, AppName + ".lnk"), exePath);

                if (!silent)
                {
                    MessageBox.Show(
                        "安装完成。\n\n桌面已生成快捷方式「" + AppName + "」。\n" +
                        "首次打开如果提示连不上服务器，填入服务器地址即可（默认 http://localhost:8088）。",
                        AppName,
                        MessageBoxButtons.OK,
                        MessageBoxIcon.Information);
                }

                if (!silent)
                {
                    try { Process.Start(exePath); } catch { }
                }
                return 0;
            }
            catch (Exception ex)
            {
                if (!silent)
                {
                    MessageBox.Show("安装失败：" + ex.Message, AppName, MessageBoxButtons.OK, MessageBoxIcon.Error);
                }
                return 2;
            }
        }

        private static int DoUninstall(string root, string appDir, bool silent)
        {
            if (!silent)
            {
                DialogResult r = MessageBox.Show(
                    "确定卸载「" + AppName + "」吗？\n\n只删除程序文件，不会动你的服务器数据。",
                    AppName + " · 卸载",
                    MessageBoxButtons.OKCancel,
                    MessageBoxIcon.Question);
                if (r != DialogResult.OK)
                {
                    return 1;
                }
            }

            TryDelete(Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory),
                AppName + ".lnk"));
            TryDelete(Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.Programs),
                AppName + ".lnk"));

            try
            {
                if (Directory.Exists(appDir))
                {
                    Directory.Delete(appDir, true);
                }
                // 用户配置（服务器地址）保留，避免重装后又要填一遍
                string uninst = Path.Combine(root, "卸载.bat");
                TryDelete(uninst);
            }
            catch
            {
            }

            if (!silent)
            {
                MessageBox.Show("已卸载。", AppName, MessageBoxButtons.OK, MessageBoxIcon.Information);
            }
            return 0;
        }

        private static void WriteUninstaller(string root, string appDir)
        {
            string self = Assembly.GetExecutingAssembly().Location;
            string bat = Path.Combine(root, "卸载.bat");
            string content =
                "@echo off\r\n" +
                "chcp 65001 >nul\r\n" +
                "start \"\" \"" + self + "\" /u\r\n";
            try { File.WriteAllText(bat, content, System.Text.Encoding.Default); } catch { }
        }

        private static void CreateShortcut(string linkPath, string targetPath)
        {
            try
            {
                Type shellType = Type.GetTypeFromProgID("WScript.Shell");
                if (shellType == null)
                {
                    return;
                }
                object shell = Activator.CreateInstance(shellType);
                object shortcut = shellType.InvokeMember(
                    "CreateShortcut", BindingFlags.InvokeMethod, null, shell, new object[] { linkPath });

                Type lnkType = shortcut.GetType();
                lnkType.InvokeMember("TargetPath", BindingFlags.SetProperty, null, shortcut, new object[] { targetPath });
                lnkType.InvokeMember("WorkingDirectory", BindingFlags.SetProperty, null, shortcut,
                    new object[] { Path.GetDirectoryName(targetPath) });
                lnkType.InvokeMember("IconLocation", BindingFlags.SetProperty, null, shortcut,
                    new object[] { targetPath + ",0" });
                lnkType.InvokeMember("Description", BindingFlags.SetProperty, null, shortcut,
                    new object[] { AppName });
                lnkType.InvokeMember("Save", BindingFlags.InvokeMethod, null, shortcut, null);
            }
            catch
            {
            }
        }

        private static void TryDelete(string path)
        {
            try
            {
                if (File.Exists(path))
                {
                    File.Delete(path);
                }
            }
            catch
            {
            }
        }
    }
}
