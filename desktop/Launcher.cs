using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Reflection;
using System.Text;
using System.Threading;
using System.Windows.Forms;

// Read-only, loopback-only origin. No file system paths, uploads, telemetry or external URLs.
static class Launcher
{
    static readonly TcpListener Server = new TcpListener(IPAddress.Loopback, 0);
    static readonly Assembly Assets = Assembly.GetExecutingAssembly();
    static string host;

    static void Serve(object socket)
    {
        using (var client = (TcpClient)socket)
        try {
            client.ReceiveTimeout = 5000;
            client.SendTimeout = 15000;
            using (var io = client.GetStream()) {
                var header = new StringBuilder();
                while (header.Length < 8192) {
                    int c = io.ReadByte();
                    if (c < 0) return;
                    header.Append((char)c);
                    if (c == 10 && header.Length >= 4 && header.ToString(header.Length - 4, 4) == "\r\n\r\n") break;
                }
                var request = header.ToString();
                if (!request.EndsWith("\r\n\r\n") ||
                    request.IndexOf("\r\nHost: " + host + "\r\n", StringComparison.OrdinalIgnoreCase) < 0) return;
                var items = request.Split('\r')[0].Split(' ');
                if (items.Length != 3 || items[0] != "GET" || !items[1].StartsWith("/")) return;
                string path = items[1].Substring(1);
                using (var content = Assets.GetManifestResourceStream("web/" + path)) {
                    if (content == null) {
                        var missing = Encoding.ASCII.GetBytes("HTTP/1.1 404 Not Found\r\nConnection: close\r\nContent-Length: 0\r\n\r\n");
                        io.Write(missing, 0, missing.Length);
                        return;
                    }
                    var type = path.EndsWith(".html") ? "text/html; charset=utf-8" :
                        path.EndsWith(".css") ? "text/css" :
                        path.EndsWith(".js") || path.EndsWith(".mjs") ? "text/javascript" : "application/octet-stream";
                    var headers = Encoding.ASCII.GetBytes("HTTP/1.1 200 OK\r\nConnection: close\r\nCache-Control: no-store\r\n" +
                        "X-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\nContent-Type: " + type +
                        "\r\nContent-Length: " + content.Length + "\r\n\r\n");
                    io.Write(headers, 0, headers.Length);
                    content.CopyTo(io);
                }
            }
        } catch (IOException) { } catch (SocketException) { }
    }

    [STAThread]
    static void Main(string[] args)
    {
        Server.Start();
        host = Server.LocalEndpoint.ToString();
        string url = "http://" + host + "/offline.html";
        var thread = new Thread(() => {
            try { while (true) ThreadPool.QueueUserWorkItem(Serve, Server.AcceptTcpClient()); }
            catch (SocketException) { }
        }) { IsBackground = true };
        thread.Start();
        if (args.Length == 1 && args[0] == "--test") {
            Console.WriteLine(url);
            Console.ReadLine();
        } else {
            Application.EnableVisualStyles();
            var window = new Form { Text = "EcoTrace • Scope 2", ClientSize = new Size(440, 136),
                StartPosition = FormStartPosition.CenterScreen, MaximizeBox = false, FormBorderStyle = FormBorderStyle.FixedDialog };
            var help = new Label { Left = 18, Top = 15, Width = 410, Height = 54,
                Text = "Đối chiếu hóa đơn ngay trên máy. Dùng Edge hoặc Chrome.\nĐóng thẻ trình duyệt sau khi lưu, rồi đóng cửa sổ này." };
            var open = new Button { Left = 18, Top = 77, Width = 185, Height = 35, Text = "Mở EcoTrace" };
            open.Click += (s,e) => Process.Start(new ProcessStartInfo(url) { UseShellExecute = true });
            window.Controls.AddRange(new Control[] { help, open });
            window.Shown += (s,e) => open.PerformClick();
            Application.Run(window);
        }
        Server.Stop();
    }
}
