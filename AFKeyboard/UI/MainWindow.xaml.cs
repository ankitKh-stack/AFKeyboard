using System.ComponentModel;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Automation.Peers;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Animation;
using Microsoft.Win32;

namespace AFKeyboard.UI;

/// <summary>
/// Branded WPF main window with Home. Closing it hides it to the tray;
/// Dictation updates never call Show() or Activate() so it never steals focus.
/// </summary>
public partial class MainWindow : Window
{
    private const int WM_SETTINGCHANGE = 0x001A;
    private const double KeyDepressOffset = 4.0;

    private readonly Action _openSettings;
    private readonly Action _openVocabulary;
    private HwndSource? _hwndSource;
    private HomeState? _lastState;
    private bool _isDark;
    private bool _allowClose;

    public MainWindow(Action openSettings, Action openVocabulary)
    {
        _openSettings = openSettings;
        _openVocabulary = openVocabulary;
        InitializeComponent();
        ApplyTheme();
        SystemEvents.UserPreferenceChanged += OnUserPreferenceChanged;
    }

    public void UpdateState(HomeState state)
    {
        if (state == _lastState)
            return;

        var previous = _lastState;
        _lastState = state;

        KeyLabelText.Text = state.KeyLabel;
        AutomationProperties.SetName(KeyLabelText, $"Trigger key: {state.KeyLabel}");
        HeadingText.Text = state.Heading;
        SubtitleText.Text = state.Subtitle;

        if (state.StatusBadge is not null)
        {
            StatusBadgeText.Text = state.StatusBadge;
            StatusBadgeBorder.Visibility = Visibility.Visible;
        }
        else
        {
            StatusBadgeBorder.Visibility = Visibility.Collapsed;
        }

        MissingKeysActions.Visibility = state.Kind == HomeKind.MissingKeys ? Visibility.Visible : Visibility.Collapsed;
        KeycapContainer.Opacity = state.Kind == HomeKind.MissingKeys ? 0.58 : 1.0;

        // Orange LED lights ONLY while listening — never when idle, processing, or missing keys.
        KeyLed.SetResourceReference(System.Windows.Shapes.Shape.FillProperty,
            state.IsListening ? "ListeningLedBrush" : "IdleLedBrush");
        KeyLedGlow.Opacity = state.IsListening ? 0.65 : 0.0;

        if (previous is null || previous.IsKeyPressed != state.IsKeyPressed)
            UpdateKeyDepression(state.IsKeyPressed);

        if (IsVisible && previous is not null)
        {
            if (previous.Heading != state.Heading)
                RaiseLiveRegionChanged(HeadingText);
            if (previous.Subtitle != state.Subtitle)
                RaiseLiveRegionChanged(SubtitleText);
        }
    }

    public void BringToFront()
    {
        ApplyTheme();
        if (!IsVisible) Show();
        if (WindowState == WindowState.Minimized) WindowState = WindowState.Normal;
        Activate();
        if (!IsActive)
        {
            Topmost = true;
            Topmost = false;
            Activate();
        }
    }

    public void CloseForExit()
    {
        _allowClose = true;
        Close();
    }

    protected override void OnSourceInitialized(EventArgs e)
    {
        base.OnSourceInitialized(e);
        _hwndSource = PresentationSource.FromVisual(this) as HwndSource;
        _hwndSource?.AddHook(WndProc);
        AppTheme.ApplyWindowFrame(_hwndSource?.Handle ?? 0, _isDark);
    }

    protected override void OnClosing(CancelEventArgs e)
    {
        if (!_allowClose)
        {
            e.Cancel = true;
            Hide();
            return;
        }
        base.OnClosing(e);
    }

    protected override void OnClosed(EventArgs e)
    {
        SystemEvents.UserPreferenceChanged -= OnUserPreferenceChanged;
        _hwndSource?.RemoveHook(WndProc);
        base.OnClosed(e);
    }

    private void UpdateKeyDepression(bool pressed)
    {
        var targetY = pressed ? KeyDepressOffset : 0.0;
        KeyBaseShadow.ShadowDepth = pressed ? 1.5 : 4.0;
        KeyBaseShadow.BlurRadius = pressed ? 6.0 : 14.0;

        if (IsVisible && SystemParameters.ClientAreaAnimation)
        {
            var anim = new DoubleAnimation(targetY, TimeSpan.FromMilliseconds(75))
            {
                EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut },
            };
            KeyTopTransform.BeginAnimation(TranslateTransform.YProperty, anim);
        }
        else
        {
            KeyTopTransform.BeginAnimation(TranslateTransform.YProperty, null);
            KeyTopTransform.Y = targetY;
        }
    }

    private void ApplyTheme()
    {
        var dark = AppTheme.IsWindowsDarkMode();
        if (_hwndSource is not null && dark == _isDark && Resources.Contains("WindowBackgroundBrush"))
            return;

        _isDark = dark;
        AppTheme.Apply(Resources, dark);
        if (_hwndSource is not null)
            AppTheme.ApplyWindowFrame(_hwndSource.Handle, dark);
    }

    private nint WndProc(nint hwnd, int msg, nint wParam, nint lParam, ref bool handled)
    {
        if (msg == WM_SETTINGCHANGE)
            Dispatcher.BeginInvoke(ApplyTheme);
        return 0;
    }

    private void OnUserPreferenceChanged(object sender, UserPreferenceChangedEventArgs e)
    {
        if (e.Category == UserPreferenceCategory.General)
            Dispatcher.BeginInvoke(ApplyTheme);
    }

    private static void RaiseLiveRegionChanged(UIElement element)
    {
        if (UIElementAutomationPeer.CreatePeerForElement(element) is { } peer)
            peer.RaiseAutomationEvent(AutomationEvents.LiveRegionChanged);
    }

    private void OnHomeClick(object sender, RoutedEventArgs e) => HomeNavButton.Focus();

    private void OnVocabularyClick(object sender, RoutedEventArgs e) => _openVocabulary();

    private void OnSettingsClick(object sender, RoutedEventArgs e) => _openSettings();

    private void OnCloseClick(object sender, RoutedEventArgs e) => Close();
}
