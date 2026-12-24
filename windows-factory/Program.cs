using System.Reflection;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

namespace ChatGPTBackup.Windows;

internal static class Program
{
    [STAThread]
    private static void Main()
    {
        ApplicationConfiguration.Initialize();
        Application.Run(new ArchiveWindow());
    }
}
internal sealed class ArchiveWindow : Form
{
    private const string Origin = "https://chatgptbackup.factory.invalid";
    private const string Home = Origin + "/index.html";
    private const string Policy = "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; worker-src 'self' blob:; img-src 'self' blob: data:; media-src blob: data:; font-src 'self'; manifest-src 'self'; connect-src 'none'; object-src 'none'; frame-src 'none'; base-uri 'none'; form-action 'none'";
    private static readonly IReadOnlyDictionary<string, string> Assets = new Dictionary<string, string>(StringComparer.Ordinal)
    {
        ["/index.html"]="text/html; charset=utf-8",
        ["/styles.css"]="text/css; charset=utf-8",
        ["/app.js"]="application/javascript; charset=utf-8",
        ["/parser.worker.js"]="application/javascript; charset=utf-8",
        ["/zip.js"]="application/javascript; charset=utf-8",
        ["/icon.svg"]="image/svg+xml",
        ["/manifest.webmanifest"]="application/manifest+json"
    };
    private readonly WebView2 view = new() { Dock = DockStyle.Fill };
    private CoreWebView2Environment? environment;
    public ArchiveWindow()
    {
        Text = "ChatGPTBackup — Offline Archive";
        Width = 1120; Height = 780; MinimumSize = new(600, 450);
        StartPosition = FormStartPosition.CenterScreen;
        Controls.Add(view);
        Shown += async (_, _) => await InitializeView();
    }
    private static bool IsLocalAsset(string raw, out string path)
    {
        path = "";
        if (!Uri.TryCreate(raw, UriKind.Absolute, out var u) ||
            u.Scheme != "https" || u.Host != "chatgptbackup.factory.invalid" || !u.IsDefaultPort ||
            u.UserInfo.Length != 0 || u.Query.Length != 0 || u.Fragment.Length != 0 ||
            raw.Contains('%') || raw.Contains('\\'))
            return false;
        path = u.AbsolutePath;
        // Do not let URI normalization turn attacker-chosen path into an approved asset.
        return raw.Equals(Origin + path, StringComparison.Ordinal) && Assets.ContainsKey(path);
    }
    private static bool IsLocalBlob(string uri) =>
        uri.StartsWith("blob:" + Origin + "/", StringComparison.Ordinal) &&
        Guid.TryParse(uri.Substring(("blob:" + Origin + "/").Length), out _);
    private async Task InitializeView()
    {
        try
        {
            var profile = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "Somniel", "ChatGPTBackup", "WindowsFactoryV1");
            Directory.CreateDirectory(profile);
            // The application itself has no HTTP client, no updater, and no account integration.
            var options = new CoreWebView2EnvironmentOptions(
                "--disable-background-networking --disable-component-update --disable-sync --no-first-run --disable-features=OptimizationHints,MediaRouter,AutofillServerCommunication");
            environment = await CoreWebView2Environment.CreateAsync(null, profile, options);
            await view.EnsureCoreWebView2Async(environment);
            Configure(view.CoreWebView2, false);
            view.CoreWebView2.Navigate(Home);
        }
        catch
        {
            MessageBox.Show(this, "Offline archive viewer could not start. The Microsoft Edge WebView2 Runtime must already be installed.",
                "ChatGPTBackup", MessageBoxButtons.OK, MessageBoxIcon.Error);
            Close();
        }
    }
    private void Configure(CoreWebView2 core, bool preview)
    {
        core.Settings.AreDefaultScriptDialogsEnabled = false;
        core.Settings.IsWebMessageEnabled = false;
        core.Settings.AreHostObjectsAllowed = false;
        core.Settings.AreDevToolsEnabled = false;
        core.Settings.IsStatusBarEnabled = false;
        core.Settings.IsGeneralAutofillEnabled = false;
        core.Settings.IsPasswordAutosaveEnabled = false;
        core.Settings.IsScriptEnabled = !preview;
        core.PermissionRequested += (_, e) => { e.State = CoreWebView2PermissionState.Deny; e.SavesInProfile = false; };
        core.NavigationStarting += (_, e) =>
        {
            if (preview ? !IsLocalBlob(e.Uri) : e.Uri != Home)
                e.Cancel = true;
        };
        core.FrameNavigationStarting += (_, e) => e.Cancel = true;
        core.AddWebResourceRequestedFilter("*", CoreWebView2WebResourceContext.All, CoreWebView2WebResourceRequestSourceKinds.All);
        core.WebResourceRequested += (_, e) =>
        {
            if (IsLocalBlob(e.Request.Uri) || e.Request.Uri.StartsWith("data:", StringComparison.Ordinal))
                return; // browser-owned local object/data only; no network
            if (!preview && e.Request.Method == "GET" && IsLocalAsset(e.Request.Uri, out var path))
            {
                var stream = Assembly.GetExecutingAssembly().GetManifestResourceStream("Factory." + path.Substring(1));
                if (stream != null)
                {
                    e.Response = environment!.CreateWebResourceResponse(stream, 200, "OK",
                        "Content-Type: " + Assets[path] + "\r\nContent-Security-Policy: " + Policy +
                        "\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\nCache-Control: no-store");
                    return;
                }
            }
            e.Response = environment!.CreateWebResourceResponse(new MemoryStream(), 403, "Offline only",
                "Content-Type: text/plain\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff");
        };
        core.NewWindowRequested += async (_, e) =>
        {
            if (preview || !IsLocalBlob(e.Uri) || environment == null)
            {
                e.Handled = true; return;
            }
            var deferral = e.GetDeferral();
            Form? child = null;
            try
            {
                child = new Form { Text = "Local archive attachment", Width = 900, Height = 720, StartPosition = FormStartPosition.CenterParent };
                var panel = new WebView2 { Dock = DockStyle.Fill };
                child.Controls.Add(panel);
                await panel.EnsureCoreWebView2Async(environment);
                Configure(panel.CoreWebView2, true);
                e.NewWindow = panel.CoreWebView2;
                e.Handled = true;
                child.Show(this);
            }
            catch
            {
                child?.Dispose();
                e.Handled = true;
            }
            finally { deferral.Complete(); }
        };
        core.DownloadStarting += (_, e) =>
        {
            if (!IsLocalBlob(e.DownloadOperation.Uri)) { e.Cancel = true; return; }
            // Only a user-chosen destination for a local archive attachment.
            using var choose = new SaveFileDialog { FileName = Path.GetFileName(e.ResultFilePath), OverwritePrompt = true };
            if (choose.ShowDialog(this) != DialogResult.OK) { e.Cancel = true; return; }
            e.ResultFilePath = choose.FileName;
            e.Handled = true;
        };
        core.ServerCertificateErrorDetected += (_, e) => e.Action = CoreWebView2ServerCertificateErrorAction.Cancel;
        core.BasicAuthenticationRequested += (_, e) => e.Cancel = true;
    }
}
