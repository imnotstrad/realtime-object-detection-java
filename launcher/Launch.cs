using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Reflection;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Windows.Forms;
using Microsoft.Win32;

[assembly: AssemblyTitle("Java Real-Time Object Detection")]
[assembly: AssemblyDescription("One-click launcher for the Java object detection app")]
[assembly: AssemblyProduct("Java Real-Time Object Detection")]
[assembly: AssemblyCompany("imnotstrad")]
[assembly: AssemblyCopyright("Apache-2.0")]
[assembly: AssemblyVersion("1.0.0.0")]
[assembly: AssemblyFileVersion("1.0.0.0")]

/// <summary>
/// One-click Windows launcher: locates a JDK 17+, builds the shaded jar when
/// needed, then starts the Swing app with no console window.
/// Compile with: launcher\build-launcher.ps1
/// </summary>
internal static class Program
{
    private const string JarRelativePath = @"target\object-detection.jar";
    private const string RequiredJava = "17";

    [STAThread]
    private static int Main(string[] args)
    {
        Application.EnableVisualStyles();
        Application.SetCompatibleTextRenderingDefault(false);

        string dir = AppDomain.CurrentDomain.BaseDirectory.TrimEnd('\\');
        string pom = Path.Combine(dir, "pom.xml");
        string jar = Path.Combine(dir, JarRelativePath);

        if (!File.Exists(pom) || !File.Exists(Path.Combine(dir, "mvnw.cmd")))
        {
            Fail("This launcher must stay in the project folder.\n\n"
                + "Put \"Launch Object Detection.exe\" next to \"pom.xml\".\n\n"
                + "Current folder:\n" + dir);
            return 1;
        }

        List<JavaInfo> javas = JavaLocator.FindAll();
        JavaInfo java = null;
        foreach (JavaInfo candidate in javas)
        {
            if (candidate.Major >= 17)
            {
                java = candidate;
                break;
            }
        }

        if (java == null)
        {
            StringBuilder message = new StringBuilder();
            message.Append("Java 17 or newer is required, but it was not found.\n\n");
            if (javas.Count > 0)
            {
                message.Append("Java versions found:\n");
                foreach (JavaInfo candidate in javas)
                {
                    message.Append("  - ").Append(candidate.DisplayVersion)
                        .Append("  (").Append(candidate.Exe).Append(")\n");
                }
                message.Append("\n");
            }
            message.Append("Install a JDK 17+ from https://adoptium.net and try again,\n"
                + "or set JAVA_HOME to the JDK folder.");
            Fail(message.ToString());
            return 1;
        }

        if (!File.Exists(Path.Combine(dir, @"models\dfine-nano\model.onnx")))
        {
            Fail("The detection model is missing.\n\nExpected:\n"
                + Path.Combine(dir, @"models\dfine-nano\model.onnx"));
            return 1;
        }

        bool forceBuild = Array.IndexOf(args, "--rebuild") >= 0;
        if (forceBuild || NeedsBuild(dir, jar))
        {
            BuildResult result = RunBuild(dir, java);
            if (!result.Success || !File.Exists(jar))
            {
                Fail("The first-run build failed (exit code " + result.ExitCode + ").\n\n"
                    + "Log: " + result.LogPath + "\n\n"
                    + "Check your internet connection: Maven downloads the\n"
                    + "dependencies once, then later launches are instant.");
                return 2;
            }
        }

        return StartApp(dir, jar, java);
    }

    private static int StartApp(string dir, string jar, JavaInfo java)
    {
        string arguments = "--enable-native-access=ALL-UNNAMED"
            + " -Dfile.encoding=UTF-8"
            + " -jar \"" + jar + "\"";

        ProcessStartInfo start = new ProcessStartInfo(java.Exe, arguments);
        start.WorkingDirectory = dir;
        start.UseShellExecute = false;
        // Do not set WindowStyle: javaw is a GUI app and SW_HIDE would make
        // the first Swing window start hidden/minimized.
        start.CreateNoWindow = true;

        Process process;
        try
        {
            process = Process.Start(start);
        }
        catch (Exception error)
        {
            Fail("The app could not be started.\n\n" + error.Message);
            return 3;
        }

        if (process == null)
        {
            Fail("The app could not be started.");
            return 3;
        }

        // If it dies immediately, surface a useful error instead of failing silently.
        if (process.WaitForExit(3000))
        {
            if (process.ExitCode != 0)
            {
                Fail("The app closed immediately (exit code " + process.ExitCode + ").\n\n"
                    + "Run \"run.bat\" once to see the console output for details.");
                return process.ExitCode;
            }
        }

        process.Dispose();
        return 0;
    }

    private static bool NeedsBuild(string dir, string jar)
    {
        if (!File.Exists(jar))
        {
            return true;
        }

        DateTime jarTime = File.GetLastWriteTimeUtc(jar);
        DateTime newest = File.GetLastWriteTimeUtc(Path.Combine(dir, "pom.xml"));

        string src = Path.Combine(dir, "src");
        if (Directory.Exists(src))
        {
            foreach (string file in Directory.GetFiles(src, "*.java", SearchOption.AllDirectories))
            {
                DateTime changed = File.GetLastWriteTimeUtc(file);
                if (changed > newest)
                {
                    newest = changed;
                }
            }
        }

        return newest > jarTime.AddSeconds(1);
    }

    private static BuildResult RunBuild(string dir, JavaInfo java)
    {
        string logPath = Path.Combine(dir, @"target\launcher-build.log");
        Directory.CreateDirectory(Path.GetDirectoryName(logPath));

        BuildResult result = new BuildResult();
        result.LogPath = logPath;

        using (FileStream stream = new FileStream(logPath, FileMode.Create, FileAccess.Write, FileShare.Read))
        using (StreamWriter log = new StreamWriter(stream, new UTF8Encoding(false)))
        {
            log.WriteLine("Building Java Real-Time Object Detection");
            log.WriteLine("Java: " + java.Exe);
            log.WriteLine("Date: " + DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss"));
            log.WriteLine(new string('-', 70));
            log.Flush();

            ProcessStartInfo start = new ProcessStartInfo(
                "cmd.exe", "/d /c \"mvnw.cmd -q -DskipTests package\"");
            start.WorkingDirectory = dir;
            start.UseShellExecute = false;
            start.CreateNoWindow = true;
            start.RedirectStandardOutput = true;
            start.RedirectStandardError = true;
            start.EnvironmentVariables["JAVA_HOME"] =
                Path.GetDirectoryName(Path.GetDirectoryName(java.Exe));

            try
            {
                using (Process process = new Process())
                {
                    process.StartInfo = start;
                    process.OutputDataReceived += delegate(object sender, DataReceivedEventArgs e)
                    {
                        if (e.Data != null)
                        {
                            lock (log)
                            {
                                log.WriteLine(e.Data);
                                log.Flush();
                            }
                        }
                    };
                    process.ErrorDataReceived += delegate(object sender, DataReceivedEventArgs e)
                    {
                        if (e.Data != null)
                        {
                            lock (log)
                            {
                                log.WriteLine(e.Data);
                                log.Flush();
                            }
                        }
                    };

                    using (BuildForm form = new BuildForm())
                    {
                        Thread worker = new Thread(delegate()
                        {
                            try
                            {
                                process.Start();
                                process.BeginOutputReadLine();
                                process.BeginErrorReadLine();
                                process.WaitForExit();
                                process.WaitForExit();
                                result.ExitCode = process.ExitCode;
                                result.Success = process.ExitCode == 0;
                            }
                            catch (Exception error)
                            {
                                lock (log)
                                {
                                    log.WriteLine();
                                    log.WriteLine("Launch error: " + error);
                                    log.Flush();
                                }
                                result.Success = false;
                                result.ExitCode = -1;
                            }
                            finally
                            {
                                if (!form.IsDisposed)
                                {
                                    try { form.BeginInvoke(new Action(form.Close)); }
                                    catch (InvalidOperationException) { }
                                }
                            }
                        });
                        worker.IsBackground = true;

                        // Start only once the dialog is on screen, so the build
                        // can never finish before the form has a handle to close.
                        form.Shown += delegate { worker.Start(); };
                        form.ShowDialog();
                    }
                }
            }
            catch (Exception error)
            {
                log.WriteLine();
                log.WriteLine("Launch error: " + error);
                result.Success = false;
                result.ExitCode = -1;
            }
        }

        return result;
    }

    private static void Fail(string message)
    {
        MessageBox.Show(message, "Java Real-Time Object Detection",
            MessageBoxButtons.OK, MessageBoxIcon.Error);
    }

    private sealed class BuildResult
    {
        public bool Success;
        public int ExitCode;
        public string LogPath;
    }
}

/// <summary>Small modal window shown while Maven builds on first run.</summary>
internal sealed class BuildForm : Form
{
    public BuildForm()
    {
        Text = "Java Real-Time Object Detection";
        Font = new Font("Segoe UI", 9f);
        FormBorderStyle = FormBorderStyle.FixedDialog;
        StartPosition = FormStartPosition.CenterScreen;
        MaximizeBox = false;
        MinimizeBox = false;
        ControlBox = false;
        ShowInTaskbar = true;
        TopMost = true;
        ClientSize = new Size(470, 148);
        BackColor = Color.White;

        try
        {
            Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
        }
        catch (Exception)
        {
        }

        Label title = new Label();
        title.Text = "Building the app for the first time";
        title.Font = new Font("Segoe UI Semibold", 11f);
        title.AutoSize = true;
        title.Location = new Point(20, 18);

        Label detail = new Label();
        detail.Text = "Downloading Maven dependencies once. This can take a few minutes.";
        detail.AutoSize = false;
        detail.Size = new Size(430, 18);
        detail.Location = new Point(20, 48);

        Label hint = new Label();
        hint.Text = "Later launches start immediately.";
        hint.AutoSize = true;
        hint.ForeColor = Color.Gray;
        hint.Location = new Point(20, 68);

        ProgressBar bar = new ProgressBar();
        bar.Style = ProgressBarStyle.Marquee;
        bar.MarqueeAnimationSpeed = 30;
        bar.Location = new Point(20, 96);
        bar.Size = new Size(430, 18);

        Controls.Add(title);
        Controls.Add(detail);
        Controls.Add(hint);
        Controls.Add(bar);
    }
}

internal sealed class JavaInfo
{
    public string Exe;
    public string Version;
    public int Major;

    public string DisplayVersion
    {
        get
        {
            if (!string.IsNullOrEmpty(Version))
            {
                return Version;
            }
            return "unknown version";
        }
    }
}

/// <summary>Finds installed JDKs from JAVA_HOME, PATH, the registry and common folders.</summary>
internal static class JavaLocator
{
    public static List<JavaInfo> FindAll()
    {
        List<string> candidates = new List<string>();

        AddCandidate(candidates, Environment.GetEnvironmentVariable("JAVA_HOME"));

        string path = Environment.GetEnvironmentVariable("PATH");
        if (!string.IsNullOrEmpty(path))
        {
            foreach (string entry in path.Split(';'))
            {
                string clean = entry.Trim().Trim('"');
                if (clean.Length > 0)
                {
                    AddExecutable(candidates, Path.Combine(clean, "javaw.exe"));
                }
            }
        }

        AddFromRegistry(candidates, RegistryView.Registry64);
        AddFromRegistry(candidates, RegistryView.Registry32);

        string programFiles = Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles);
        string programFilesX86 = Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86);
        string[] vendors = new string[]
        {
            "Java", @"Eclipse Adoptium", @"Eclipse Foundation", "Microsoft",
            "Amazon Corretto", "Zulu", "BellSoft", @"Semeru", @"RedHat"
        };
        foreach (string root in new string[] { programFiles, programFilesX86 })
        {
            if (string.IsNullOrEmpty(root))
            {
                continue;
            }
            foreach (string vendor in vendors)
            {
                string folder = Path.Combine(root, vendor);
                if (!Directory.Exists(folder))
                {
                    continue;
                }
                try
                {
                    foreach (string child in Directory.GetDirectories(folder))
                    {
                        AddExecutable(candidates, Path.Combine(child, @"bin\javaw.exe"));
                    }
                }
                catch (Exception)
                {
                }
            }
        }

        List<JavaInfo> found = new List<JavaInfo>();
        foreach (string exe in candidates)
        {
            JavaInfo info = new JavaInfo();
            info.Exe = exe;
            info.Version = ReadVersion(exe);
            info.Major = ParseMajor(info.Version);
            found.Add(info);
        }

        // Newest first so a modern JDK wins over an old one on PATH.
        found.Sort(delegate(JavaInfo a, JavaInfo b) { return b.Major.CompareTo(a.Major); });
        return found;
    }

    private static void AddCandidate(List<string> candidates, string javaHome)
    {
        if (string.IsNullOrEmpty(javaHome))
        {
            return;
        }
        AddExecutable(candidates, Path.Combine(javaHome.Trim().Trim('"'), @"bin\javaw.exe"));
    }

    private static void AddExecutable(List<string> candidates, string exe)
    {
        if (!File.Exists(exe))
        {
            return;
        }
        string full;
        try
        {
            full = Path.GetFullPath(exe);
        }
        catch (Exception)
        {
            return;
        }
        foreach (string existing in candidates)
        {
            if (string.Equals(existing, full, StringComparison.OrdinalIgnoreCase))
            {
                return;
            }
        }
        candidates.Add(full);
    }

    private static void AddFromRegistry(List<string> candidates, RegistryView view)
    {
        string[] keys = new string[]
        {
            @"SOFTWARE\JavaSoft\JDK",
            @"SOFTWARE\JavaSoft\Java Development Kit",
            @"SOFTWARE\JavaSoft\JRE"
        };

        foreach (string keyName in keys)
        {
            try
            {
                using (RegistryKey baseKey = RegistryKey.OpenBaseKey(RegistryHive.LocalMachine, view))
                using (RegistryKey key = baseKey.OpenSubKey(keyName))
                {
                    if (key == null)
                    {
                        continue;
                    }
                    foreach (string version in key.GetSubKeyNames())
                    {
                        using (RegistryKey versionKey = key.OpenSubKey(version))
                        {
                            if (versionKey == null)
                            {
                                continue;
                            }
                            object home = versionKey.GetValue("JavaHome");
                            if (home is string)
                            {
                                AddCandidate(candidates, (string)home);
                            }
                        }
                    }
                }
            }
            catch (Exception)
            {
            }
        }
    }

    private static string ReadVersion(string javawExe)
    {
        string javaExe = Path.Combine(Path.GetDirectoryName(javawExe), "java.exe");
        if (!File.Exists(javaExe))
        {
            javaExe = javawExe;
        }

        try
        {
            ProcessStartInfo start = new ProcessStartInfo(javaExe, "-version");
            start.UseShellExecute = false;
            start.CreateNoWindow = true;
            start.RedirectStandardOutput = true;
            start.RedirectStandardError = true;

            using (Process process = Process.Start(start))
            {
                if (process == null)
                {
                    return null;
                }
                string text = process.StandardError.ReadToEnd() + process.StandardOutput.ReadToEnd();
                if (!process.WaitForExit(5000))
                {
                    try { process.Kill(); }
                    catch (Exception) { }
                    return null;
                }
                return ExtractVersion(text);
            }
        }
        catch (Exception)
        {
            return null;
        }
    }

    private static string ExtractVersion(string text)
    {
        if (string.IsNullOrEmpty(text))
        {
            return null;
        }
        Match match = Regex.Match(text, "version \"([^\"]+)\"");
        if (match.Success)
        {
            return match.Groups[1].Value;
        }
        return null;
    }

    private static int ParseMajor(string version)
    {
        if (string.IsNullOrEmpty(version))
        {
            return 0;
        }
        Match match = Regex.Match(version, "^1\\.(\\d+)");
        if (match.Success)
        {
            return int.Parse(match.Groups[1].Value);
        }
        match = Regex.Match(version, "^(\\d+)");
        if (match.Success)
        {
            return int.Parse(match.Groups[1].Value);
        }
        return 0;
    }
}
