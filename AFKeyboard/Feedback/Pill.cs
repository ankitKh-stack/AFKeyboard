using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Effects;
using System.Windows.Shapes;
using System.Windows.Threading;
using AFKeyboard.Trigger;
using AFKeyboard.UI;
using Microsoft.Win32;
using MediaBrush = System.Windows.Media.Brush;
using MediaColor = System.Windows.Media.Color;
using MediaFontFamily = System.Windows.Media.FontFamily;
using MediaRectangle = System.Windows.Shapes.Rectangle;

namespace AFKeyboard.Feedback;

public enum PillMessageIcon { Error, Clipboard, Info }

/// <summary>
/// Branded overlay pill at the bottom-centre of the focused window's monitor.
/// Never takes focus or catches clicks, follows Light/Dark mode live, and renders vector-sharp at 100%–200% DPI.
/// </summary>
public sealed class Pill : Window, IDisposable
{
    private const int GWL_EXSTYLE = -20;
    private const int WM_SETTINGCHANGE = 0x001A;
    private const nint WS_EX_TOPMOST = 0x00000008;
    private const nint WS_EX_TRANSPARENT = 0x00000020;
    private const nint WS_EX_TOOLWINDOW = 0x00000080;
    private const nint WS_EX_NOACTIVATE = 0x08000000;
    private const uint SWP_NOSIZE = 0x0001;
    private const uint SWP_NOACTIVATE = 0x0010;
    private const uint MONITOR_DEFAULTTONEAREST = 2;
    private const int MDT_EFFECTIVE_DPI = 0;

    private const int MessageMs = 2000;
    private const double BottomOffsetDips = 48;
    private const double ShadowMarginHorizontal = 12;
    private const double ShadowMarginTop = 8;
    private const double ShadowMarginBottom = 14;

    private static readonly double[] WaveformWeights = [0.34, 0.58, 0.86, 1.00, 0.78, 0.94, 0.70, 0.52, 0.34];
    private static readonly double[] WaveformPhases = [0.0, 0.8, 1.7, 2.6, 3.4, 4.2, 5.0, 5.7, 0.4];

    private static readonly MediaFontFamily BrandFont =
        new(new Uri("pack://application:,,,/"), "./Fonts/#Familjen Grotesk");

    private enum Mode { Listening, Thinking, Error, Note }

    private sealed record PillPalette(
        MediaColor SurfaceFill,
        MediaColor SurfaceBorder,
        MediaColor PrimaryInk,
        MediaColor MutedInk,
        MediaColor ListeningLed,
        MediaColor IdleDot,
        MediaColor ErrorFill,
        MediaColor ErrorBorder,
        MediaColor ErrorInk,
        MediaColor NoteFill,
        MediaColor NoteBorder,
        MediaColor NoteInk,
        double ShadowOpacity);

    private static readonly PillPalette LightPalette = new(
        SurfaceFill: Rgb(0xF6, 0xF7, 0xF8),
        SurfaceBorder: Rgb(0xCD, 0xD2, 0xD7),
        PrimaryInk: Rgb(0x23, 0x28, 0x2D),
        MutedInk: Rgb(0x52, 0x5B, 0x64),
        ListeningLed: Rgb(0xE5, 0x4D, 0x12),
        IdleDot: Rgb(0xC2, 0xC8, 0xCF),
        ErrorFill: Rgb(0xB4, 0x23, 0x18),
        ErrorBorder: Rgb(0x96, 0x1C, 0x13),
        ErrorInk: Rgb(0xFF, 0xFF, 0xFF),
        NoteFill: Rgb(0xDD, 0xE7, 0xF2),
        NoteBorder: Rgb(0xA6, 0xBE, 0xD6),
        NoteInk: Rgb(0x1E, 0x3A, 0x5F),
        ShadowOpacity: 0.16);

    private static readonly PillPalette DarkPalette = new(
        SurfaceFill: Rgb(0x34, 0x3A, 0x3F),
        SurfaceBorder: Rgb(0x11, 0x14, 0x16),
        PrimaryInk: Rgb(0xF0, 0xF2, 0xF3),
        MutedInk: Rgb(0xAD, 0xB5, 0xBC),
        ListeningLed: Rgb(0xFF, 0x6A, 0x2B),
        IdleDot: Rgb(0x4A, 0x52, 0x59),
        ErrorFill: Rgb(0xC4, 0x2B, 0x2B),
        ErrorBorder: Rgb(0x99, 0x1F, 0x1F),
        ErrorInk: Rgb(0xFF, 0xFF, 0xFF),
        NoteFill: Rgb(0x24, 0x34, 0x47),
        NoteBorder: Rgb(0x3D, 0x56, 0x72),
        NoteInk: Rgb(0xD6, 0xE6, 0xF7),
        ShadowOpacity: 0.36);

    private readonly Border _shell;
    private readonly DropShadowEffect _shellShadow;

    // Listening controls
    private readonly StackPanel _listeningPanel;
    private readonly Ellipse _ledDot;
    private readonly DropShadowEffect _ledGlow;
    private readonly MediaRectangle[] _bars;
    private readonly System.Windows.Shapes.Path _lockIcon;
    private readonly TextBlock _countdownText;

    // Thinking controls
    private readonly StackPanel _thinkingPanel;
    private readonly Ellipse[] _thinkingDots;

    // Message (Error / Note) controls
    private readonly StackPanel _messagePanel;
    private readonly System.Windows.Shapes.Path _errorIcon;
    private readonly System.Windows.Shapes.Path _clipboardIcon;
    private readonly System.Windows.Shapes.Path _infoIcon;
    private readonly TextBlock _messageText;

    private readonly DispatcherTimer _messageTimer;
    private HwndSource? _hwndSource;
    private System.Drawing.Rectangle _lastMonitorArea;
    private double _lastMonitorScale = 1.0;
    private Mode _mode;
    private int _thinkingDotIndex = 1;
    private bool _isDark;
    private bool _disposed;

    public Pill()
    {
        WindowStyle = WindowStyle.None;
        AllowsTransparency = true;
        Background = System.Windows.Media.Brushes.Transparent;
        ShowInTaskbar = false;
        ShowActivated = false;
        Topmost = true;
        ResizeMode = ResizeMode.NoResize;
        SizeToContent = SizeToContent.WidthAndHeight;
        Focusable = false;
        IsHitTestVisible = false;
        UseLayoutRounding = true;
        SnapsToDevicePixels = true;
        FontFamily = BrandFont;
        TextOptions.SetTextFormattingMode(this, TextFormattingMode.Ideal);
        TextOptions.SetTextRenderingMode(this, TextRenderingMode.ClearType);

        // Listening content: orange LED + 7 waveform bars + optional lock + optional countdown
        _ledGlow = new DropShadowEffect { ShadowDepth = 0, BlurRadius = 8, Opacity = 0.72 };
        _ledDot = new Ellipse
        {
            Width = 8,
            Height = 8,
            VerticalAlignment = VerticalAlignment.Center,
            Margin = new Thickness(0, 0, 9, 0),
            Effect = _ledGlow,
        };

        var barsPanel = new StackPanel
        {
            Orientation = System.Windows.Controls.Orientation.Horizontal,
            VerticalAlignment = VerticalAlignment.Center,
            Height = 18,
        };
        _bars = new MediaRectangle[WaveformWeights.Length];
        for (var i = 0; i < _bars.Length; i++)
        {
            _bars[i] = new MediaRectangle
            {
                Width = 2.5,
                Height = 4,
                RadiusX = 1.25,
                RadiusY = 1.25,
                VerticalAlignment = VerticalAlignment.Center,
                Margin = new Thickness(i == 0 ? 0 : 2.5, 0, 0, 0),
            };
            barsPanel.Children.Add(_bars[i]);
        }

        _lockIcon = CreateIcon("M 3,6 V 4.2 A 2.5,2.5 0 0 1 8,4.2 V 6 M 2,6 H 9 A 1,1 0 0 1 10,7 V 11 A 1,1 0 0 1 9,12 H 2 A 1,1 0 0 1 1,11 V 7 A 1,1 0 0 1 2,6 Z", 11, 13);
        _lockIcon.Margin = new Thickness(9, 0, 0, 0);
        _lockIcon.Visibility = Visibility.Collapsed;

        _countdownText = new TextBlock
        {
            FontFamily = BrandFont,
            FontSize = 12.5,
            FontWeight = FontWeights.SemiBold,
            VerticalAlignment = VerticalAlignment.Center,
            Margin = new Thickness(7, 0, 0, 0),
            Visibility = Visibility.Collapsed,
        };

        _listeningPanel = new StackPanel
        {
            Orientation = System.Windows.Controls.Orientation.Horizontal,
            VerticalAlignment = VerticalAlignment.Center,
        };
        _listeningPanel.Children.Add(_ledDot);
        _listeningPanel.Children.Add(barsPanel);
        _listeningPanel.Children.Add(_lockIcon);
        _listeningPanel.Children.Add(_countdownText);

        // Thinking content: 3 neutral dots (zero orange)
        _thinkingPanel = new StackPanel
        {
            Orientation = System.Windows.Controls.Orientation.Horizontal,
            HorizontalAlignment = System.Windows.HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
            Visibility = Visibility.Collapsed,
        };
        _thinkingDots = new Ellipse[3];
        for (var i = 0; i < 3; i++)
        {
            _thinkingDots[i] = new Ellipse
            {
                Width = 5.5,
                Height = 5.5,
                Margin = new Thickness(i == 0 ? 0 : 6, 0, 0, 0),
            };
            _thinkingPanel.Children.Add(_thinkingDots[i]);
        }

        // Message content: Error (X-circle), Clipboard note, or Info note + text
        _errorIcon = CreateIcon("M 7,1 A 6,6 0 1 0 7,13 A 6,6 0 1 0 7,1 Z M 4.7,4.7 L 9.3,9.3 M 9.3,4.7 L 4.7,9.3", 14, 14);
        _clipboardIcon = CreateIcon("M 4.5,2.5 H 3 A 1,1 0 0 0 2,3.5 V 12 A 1,1 0 0 0 3,13 H 10 A 1,1 0 0 0 11,12 V 3.5 A 1,1 0 0 0 10,2.5 H 8.5 M 4.5,1.5 H 8.5 A 0.8,0.8 0 0 1 9.3,2.3 V 3.2 A 0.8,0.8 0 0 1 8.5,4 H 4.5 A 0.8,0.8 0 0 1 3.7,3.2 V 2.3 A 0.8,0.8 0 0 1 4.5,1.5 Z", 13, 14);
        _infoIcon = CreateIcon("M 7,1 A 6,6 0 1 0 7,13 A 6,6 0 1 0 7,1 Z M 7,6.2 V 10.2 M 7,3.9 V 4.3", 14, 14);
        _errorIcon.Margin = _clipboardIcon.Margin = _infoIcon.Margin = new Thickness(0, 0, 7, 0);

        _messageText = new TextBlock
        {
            FontFamily = BrandFont,
            FontSize = 12.5,
            FontWeight = FontWeights.SemiBold,
            VerticalAlignment = VerticalAlignment.Center,
        };

        _messagePanel = new StackPanel
        {
            Orientation = System.Windows.Controls.Orientation.Horizontal,
            VerticalAlignment = VerticalAlignment.Center,
            Visibility = Visibility.Collapsed,
        };
        _messagePanel.Children.Add(_errorIcon);
        _messagePanel.Children.Add(_clipboardIcon);
        _messagePanel.Children.Add(_infoIcon);
        _messagePanel.Children.Add(_messageText);

        var body = new Grid();
        body.Children.Add(_listeningPanel);
        body.Children.Add(_thinkingPanel);
        body.Children.Add(_messagePanel);

        _shellShadow = new DropShadowEffect
        {
            Color = Colors.Black,
            Direction = 270,
            ShadowDepth = 3,
            BlurRadius = 10,
            Opacity = LightPalette.ShadowOpacity,
        };

        _shell = new Border
        {
            Height = 34,
            MinWidth = 72,
            CornerRadius = new CornerRadius(11),
            BorderThickness = new Thickness(1, 1, 1, 2),
            Padding = new Thickness(13, 0, 13, 0),
            Child = body,
            Effect = _shellShadow,
            Margin = new Thickness(ShadowMarginHorizontal, ShadowMarginTop, ShadowMarginHorizontal, ShadowMarginBottom),
        };

        Content = _shell;

        _messageTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(MessageMs) };
        _messageTimer.Tick += (_, _) =>
        {
            _messageTimer.Stop();
            Hide();
        };

        _isDark = AppTheme.IsWindowsDarkMode();
        ApplyPalette();
        SystemEvents.UserPreferenceChanged += OnUserPreferenceChanged;
    }

    /// <summary>Whole seconds left before the 2-minute cap, over its last 10 s only; otherwise null.</summary>
    public static int? SecondsLeft(long recordingStartedAt, long now)
    {
        var left = TriggerMachine.MaxRecordingMs - (now - recordingStartedAt);
        return left <= 10_000 ? (int)Math.Ceiling(Math.Max(left, 0) / 1000.0) : null;
    }

    // Peak on a -50..0 dB scale, so speech fills the bars instead of flickering near the floor.
    public static float LevelToBar(float peak) =>
        peak <= 0 ? 0 : Math.Clamp((20 * MathF.Log10(peak) + 50) / 50, 0, 1);

    /// <summary>Picks the clipboard icon for clipboard notes and the info icon for other notes such as "Not cleaned".</summary>
    public static PillMessageIcon NoteIconFor(string text) =>
        text.Contains("Copied", StringComparison.OrdinalIgnoreCase)
            ? PillMessageIcon.Clipboard
            : PillMessageIcon.Info;

    public void Recording(float level, bool handsFree, int? secondsLeft)
    {
        _mode = Mode.Listening;
        _messageTimer.Stop();

        _listeningPanel.Visibility = Visibility.Visible;
        _thinkingPanel.Visibility = Visibility.Collapsed;
        _messagePanel.Visibility = Visibility.Collapsed;
        _shell.MinWidth = 96;

        _lockIcon.Visibility = handsFree ? Visibility.Visible : Visibility.Collapsed;
        if (secondsLeft is { } s)
        {
            _countdownText.Text = $"{s}s";
            _countdownText.Visibility = Visibility.Visible;
        }
        else
        {
            _countdownText.Visibility = Visibility.Collapsed;
        }

        var normalized = LevelToBar(level);
        var animate = SystemParameters.ClientAreaAnimation;
        var phaseTime = animate ? Environment.TickCount64 / 95.0 : 0.0;
        for (var i = 0; i < _bars.Length; i++)
        {
            var motion = animate ? 0.78 + 0.22 * Math.Sin(phaseTime + WaveformPhases[i]) : 1.0;
            var height = 4.0 + 13.0 * normalized * WaveformWeights[i] * motion;
            _bars[i].Height = Math.Clamp(height, 4.0, 17.0);
        }

        Present();
    }

    public void Thinking(long now)
    {
        _mode = Mode.Thinking;
        _messageTimer.Stop();

        _listeningPanel.Visibility = Visibility.Collapsed;
        _thinkingPanel.Visibility = Visibility.Visible;
        _messagePanel.Visibility = Visibility.Collapsed;
        _shell.MinWidth = 72;

        _thinkingDotIndex = SystemParameters.ClientAreaAnimation ? (int)(now / 300 % 3) : 1;
        Present();
    }

    /// <summary>Shows a crimson error pill with an X-circle icon for ~2 s, then hides itself.</summary>
    public void ShowError(string text) => ShowMessage(Mode.Error, PillMessageIcon.Error, text);

    /// <summary>Shows a cool slate-blue note pill with a clipboard or info icon for ~2 s, then hides itself.</summary>
    public void ShowNote(string text) => ShowMessage(Mode.Note, NoteIconFor(text), text);

    /// <summary>Hides the pill unless a problem message is still showing.</summary>
    public void Clear()
    {
        if (_mode is not (Mode.Error or Mode.Note))
            Hide();
    }

    public void Dispose()
    {
        if (_disposed) return;
        _disposed = true;
        _messageTimer.Stop();
        SystemEvents.UserPreferenceChanged -= OnUserPreferenceChanged;
        _hwndSource?.RemoveHook(WndProc);
        Close();
    }

    protected override void OnSourceInitialized(EventArgs e)
    {
        base.OnSourceInitialized(e);
        _hwndSource = PresentationSource.FromVisual(this) as HwndSource;
        if (_hwndSource is not null)
        {
            var hwnd = _hwndSource.Handle;
            var exStyle = GetWindowLongPtr(hwnd, GWL_EXSTYLE);
            SetWindowLongPtr(hwnd, GWL_EXSTYLE, exStyle | WS_EX_TOPMOST | WS_EX_TRANSPARENT | WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE);
            _hwndSource.AddHook(WndProc);
        }
    }

    private void ShowMessage(Mode mode, PillMessageIcon icon, string text)
    {
        _mode = mode;
        _listeningPanel.Visibility = Visibility.Collapsed;
        _thinkingPanel.Visibility = Visibility.Collapsed;
        _messagePanel.Visibility = Visibility.Visible;
        _shell.MinWidth = 72;

        _errorIcon.Visibility = icon == PillMessageIcon.Error ? Visibility.Visible : Visibility.Collapsed;
        _clipboardIcon.Visibility = icon == PillMessageIcon.Clipboard ? Visibility.Visible : Visibility.Collapsed;
        _infoIcon.Visibility = icon == PillMessageIcon.Info ? Visibility.Visible : Visibility.Collapsed;
        _messageText.Text = text;

        Present();
        _messageTimer.Stop();
        _messageTimer.Start();
    }

    private void Present()
    {
        if (_disposed) return;

        var dark = AppTheme.IsWindowsDarkMode();
        if (dark != _isDark)
            _isDark = dark;

        ApplyPalette();

        var fg = GetForegroundWindow();
        _lastMonitorArea = Screen.FromHandle(fg).WorkingArea;
        _lastMonitorScale = GetMonitorScale(fg);

        if (!IsVisible)
            Show();

        PositionOnTargetMonitor();
    }

    protected override void OnDpiChanged(DpiScale oldDpi, DpiScale newDpi)
    {
        base.OnDpiChanged(oldDpi, newDpi);
        if (IsVisible && !_lastMonitorArea.IsEmpty)
            PositionOnTargetMonitor();
    }

    private void PositionOnTargetMonitor()
    {
        UpdateLayout();
        if (_hwndSource is null) return;
        var scale = _lastMonitorScale;
        var wPx = (int)Math.Round(ActualWidth * scale);
        var hPx = (int)Math.Round(ActualHeight * scale);
        var xPx = _lastMonitorArea.Left + (_lastMonitorArea.Width - wPx) / 2;
        var yPx = _lastMonitorArea.Bottom - hPx - (int)Math.Round((BottomOffsetDips - ShadowMarginBottom) * scale);
        SetWindowPos(_hwndSource.Handle, new nint(-1), xPx, yPx, 0, 0, SWP_NOSIZE | SWP_NOACTIVATE);
    }

    private PillPalette CurrentPalette => _isDark ? DarkPalette : LightPalette;

    private void ApplyPalette()
    {
        var p = CurrentPalette;
        _shellShadow.Opacity = p.ShadowOpacity;

        switch (_mode)
        {
            case Mode.Listening:
            case Mode.Thinking:
                _shell.Background = Brush(p.SurfaceFill);
                _shell.BorderBrush = Brush(p.SurfaceBorder);
                _ledDot.Fill = Brush(p.ListeningLed);
                _ledGlow.Color = p.ListeningLed;
                var inkBrush = Brush(p.PrimaryInk);
                var idleBrush = Brush(p.IdleDot);
                foreach (var bar in _bars) bar.Fill = inkBrush;
                for (var i = 0; i < _thinkingDots.Length; i++)
                    _thinkingDots[i].Fill = i == _thinkingDotIndex ? inkBrush : idleBrush;
                _lockIcon.Stroke = Brush(p.MutedInk);
                _countdownText.Foreground = inkBrush;
                break;

            case Mode.Error:
                _shell.Background = Brush(p.ErrorFill);
                _shell.BorderBrush = Brush(p.ErrorBorder);
                var errorInk = Brush(p.ErrorInk);
                _errorIcon.Stroke = errorInk;
                _messageText.Foreground = errorInk;
                break;

            case Mode.Note:
                _shell.Background = Brush(p.NoteFill);
                _shell.BorderBrush = Brush(p.NoteBorder);
                var noteInk = Brush(p.NoteInk);
                _clipboardIcon.Stroke = noteInk;
                _infoIcon.Stroke = noteInk;
                _messageText.Foreground = noteInk;
                break;
        }
    }

    private nint WndProc(nint hwnd, int msg, nint wParam, nint lParam, ref bool handled)
    {
        if (msg == WM_SETTINGCHANGE)
            Dispatcher.BeginInvoke(RefreshTheme);
        return 0;
    }

    private void OnUserPreferenceChanged(object sender, UserPreferenceChangedEventArgs e)
    {
        if (e.Category == UserPreferenceCategory.General)
            Dispatcher.BeginInvoke(RefreshTheme);
    }

    private void RefreshTheme()
    {
        if (_disposed) return;
        _isDark = AppTheme.IsWindowsDarkMode();
        ApplyPalette();
    }

    private static double GetMonitorScale(nint hwnd)
    {
        var monitor = MonitorFromWindow(hwnd, MONITOR_DEFAULTTONEAREST);
        if (monitor != 0 && GetDpiForMonitor(monitor, MDT_EFFECTIVE_DPI, out var dpiX, out _) == 0 && dpiX > 0)
            return dpiX / 96.0;
        return 1.0;
    }

    private static System.Windows.Shapes.Path CreateIcon(string geometry, double width, double height) => new()
    {
        Data = Geometry.Parse(geometry),
        Width = width,
        Height = height,
        Stretch = Stretch.Uniform,
        StrokeThickness = 1.5,
        StrokeStartLineCap = PenLineCap.Round,
        StrokeEndLineCap = PenLineCap.Round,
        StrokeLineJoin = PenLineJoin.Round,
        VerticalAlignment = VerticalAlignment.Center,
    };

    private static MediaColor Rgb(byte r, byte g, byte b) => MediaColor.FromRgb(r, g, b);

    private static MediaBrush Brush(MediaColor color)
    {
        var brush = new SolidColorBrush(color);
        brush.Freeze();
        return brush;
    }

    [DllImport("user32.dll")]
    private static extern nint GetForegroundWindow();

    [DllImport("user32.dll")]
    private static extern nint MonitorFromWindow(nint hwnd, uint dwFlags);

    [DllImport("shcore.dll")]
    private static extern int GetDpiForMonitor(nint hmonitor, int dpiType, out uint dpiX, out uint dpiY);

    [DllImport("user32.dll", SetLastError = true)]
    private static extern bool SetWindowPos(nint hWnd, nint hWndInsertAfter, int x, int y, int cx, int cy, uint uFlags);

    [DllImport("user32.dll", EntryPoint = "GetWindowLongPtrW")]
    private static extern nint GetWindowLongPtr(nint hWnd, int nIndex);

    [DllImport("user32.dll", EntryPoint = "SetWindowLongPtrW")]
    private static extern nint SetWindowLongPtr(nint hWnd, int nIndex, nint dwNewLong);
}
