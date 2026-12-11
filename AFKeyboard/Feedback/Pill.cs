using System.Drawing.Drawing2D;
using System.Runtime.InteropServices;
using AFKeyboard.Trigger;

namespace AFKeyboard.Feedback;

/// <summary>
/// The overlay pill at the bottom-centre of the focused window's monitor (spec §7). It never takes focus or
/// catches clicks and stays on top. A dumb view: the owner calls Recording/Thinking on every tick.
/// </summary>
public sealed class Pill : Form
{
    private const int WS_EX_TOPMOST = 0x8, WS_EX_TRANSPARENT = 0x20, WS_EX_TOOLWINDOW = 0x80, WS_EX_LAYERED = 0x80000, WS_EX_NOACTIVATE = 0x8000000;
    private const int MessageMs = 2000;
    private static readonly Color Background = Color.FromArgb(32, 32, 32);

    private enum Mode { Recording, Thinking, Message }

    private Mode _mode;
    private float _level;
    private bool _handsFree;
    private int? _secondsLeft;
    private int _thinkingDot;
    private string _message = "";
    private readonly System.Windows.Forms.Timer _messageTimer = new() { Interval = MessageMs };

    public Pill()
    {
        FormBorderStyle = FormBorderStyle.None;
        ShowInTaskbar = false;
        StartPosition = FormStartPosition.Manual;
        BackColor = Background;
        ForeColor = Color.White;
        Opacity = 0.92; // also makes Windows apply the layered style click-through needs
        DoubleBuffered = true;
        Font = new Font("Segoe UI", 9f);
        _messageTimer.Tick += (_, _) => { _messageTimer.Stop(); Hide(); };
    }

    protected override bool ShowWithoutActivation => true;

    protected override CreateParams CreateParams
    {
        get
        {
            var cp = base.CreateParams;
            cp.ExStyle |= WS_EX_TOPMOST | WS_EX_TRANSPARENT | WS_EX_TOOLWINDOW | WS_EX_LAYERED | WS_EX_NOACTIVATE;
            return cp;
        }
    }

    /// <summary>Whole seconds left before the 2-minute cap, over its last 10 s only; otherwise null.</summary>
    public static int? SecondsLeft(long recordingStartedAt, long now)
    {
        var left = TriggerMachine.MaxRecordingMs - (now - recordingStartedAt);
        return left <= 10_000 ? (int)Math.Ceiling(Math.Max(left, 0) / 1000.0) : null;
    }

    public void Recording(float level, bool handsFree, int? secondsLeft)
    {
        (_mode, _level, _handsFree, _secondsLeft) = (Mode.Recording, level, handsFree, secondsLeft);
        Present(LogicalToDeviceUnits(new Size(140, 32)));
    }

    public void Thinking(long now)
    {
        _mode = Mode.Thinking;
        _thinkingDot = (int)(now / 300 % 3); // the lit dot moves every 300 ms
        Present(LogicalToDeviceUnits(new Size(80, 32)));
    }

    /// <summary>A short coloured note for ~2 s (red failure, amber note), then the pill hides itself.</summary>
    public void Message(string text, Color color)
    {
        (_mode, _message, BackColor) = (Mode.Message, text, color);
        var width = TextRenderer.MeasureText(text, Font).Width + LogicalToDeviceUnits(28);
        Present(new Size(width, LogicalToDeviceUnits(32)));
        _messageTimer.Stop();
        _messageTimer.Start();
    }

    /// <summary>Hides the pill unless a message is still showing.</summary>
    public void Clear()
    {
        if (_mode != Mode.Message) Hide();
    }

    private void Present(Size size)
    {
        if (_mode != Mode.Message)
        {
            _messageTimer.Stop();
            BackColor = Background;
        }
        if (!Visible || Size != size)
        {
            var area = Screen.FromHandle(GetForegroundWindow()).WorkingArea;
            Bounds = new Rectangle(area.Left + (area.Width - size.Width) / 2, area.Bottom - size.Height - LogicalToDeviceUnits(48), size.Width, size.Height);
            Region?.Dispose();
            Region = new Region(Rounded(new Rectangle(Point.Empty, size)));
        }
        if (!Visible) Show();
        Invalidate();
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        var pad = LogicalToDeviceUnits(12);
        var inner = Rectangle.Inflate(ClientRectangle, -pad, -LogicalToDeviceUnits(12));

        switch (_mode)
        {
            case Mode.Recording:
                var right = inner.Right;
                if (_secondsLeft is { } s)
                {
                    var text = $"{s}s";
                    var w = TextRenderer.MeasureText(text, Font).Width;
                    TextRenderer.DrawText(g, text, Font, new Rectangle(right - w, 0, w, Height), Color.FromArgb(255, 190, 80), TextFormatFlags.VerticalCenter);
                    right -= w + LogicalToDeviceUnits(4);
                }
                if (_handsFree)
                {
                    DrawLock(g, new Rectangle(right - LogicalToDeviceUnits(10), inner.Top - LogicalToDeviceUnits(3), LogicalToDeviceUnits(10), LogicalToDeviceUnits(14)));
                    right -= LogicalToDeviceUnits(16);
                }
                var track = new Rectangle(inner.Left, inner.Top, right - inner.Left, inner.Height);
                using (var trackBrush = new SolidBrush(Color.FromArgb(70, 70, 70))) g.FillPath(trackBrush, Rounded(track));
                var fill = (int)(track.Width * LevelToBar(_level));
                if (fill > 0)
                    using (var fillBrush = new SolidBrush(Color.FromArgb(90, 200, 120)))
                        g.FillPath(fillBrush, Rounded(track with { Width = Math.Max(fill, track.Height) }));
                break;

            case Mode.Thinking:
                var dot = LogicalToDeviceUnits(6);
                var gap = LogicalToDeviceUnits(8);
                var x = (Width - (3 * dot + 2 * gap)) / 2;
                for (var i = 0; i < 3; i++)
                    using (var b = new SolidBrush(i == _thinkingDot ? Color.White : Color.FromArgb(110, 110, 110)))
                        g.FillEllipse(b, x + i * (dot + gap), (Height - dot) / 2, dot, dot);
                break;

            case Mode.Message:
                TextRenderer.DrawText(g, _message, Font, ClientRectangle, Color.White, TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter);
                break;
        }
    }

    // Peak on a -50..0 dB scale, so speech fills the bar instead of flickering near its left edge.
    private static float LevelToBar(float peak) =>
        peak <= 0 ? 0 : Math.Clamp((20 * MathF.Log10(peak) + 50) / 50, 0, 1);

    private void DrawLock(Graphics g, Rectangle r)
    {
        using var pen = new Pen(Color.White, LogicalToDeviceUnits(2));
        var body = new Rectangle(r.Left, r.Top + r.Height / 2, r.Width, r.Height / 2);
        g.DrawArc(pen, r.Left + r.Width / 6, r.Top, r.Width * 2 / 3, r.Height * 2 / 3, 180, 180);
        g.DrawLine(pen, r.Left + r.Width / 6, r.Top + r.Height / 3, r.Left + r.Width / 6, body.Top);
        g.DrawLine(pen, r.Left + r.Width * 5 / 6, r.Top + r.Height / 3, r.Left + r.Width * 5 / 6, body.Top);
        using var brush = new SolidBrush(Color.White);
        g.FillRectangle(brush, body);
    }

    private static GraphicsPath Rounded(Rectangle r)
    {
        var d = r.Height;
        var path = new GraphicsPath();
        path.AddArc(r.Left, r.Top, d, d, 90, 180);
        path.AddArc(r.Right - d, r.Top, d, d, 270, 180);
        path.CloseFigure();
        return path;
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing) _messageTimer.Dispose();
        base.Dispose(disposing);
    }

    [DllImport("user32.dll")] private static extern nint GetForegroundWindow();
}
