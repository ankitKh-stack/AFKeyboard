using System.ComponentModel;
using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Automation.Peers;
using System.Windows.Controls;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Threading;
using AFKeyboard.Diagnostics;
using AFKeyboard.Insertion;
using AFKeyboard.Pipeline;
using AFKeyboard.Settings;
using AFKeyboard.Trigger;
using Microsoft.Win32;
using Windows.ApplicationModel;

namespace AFKeyboard.UI;

public enum MainPage { Home, Vocabulary, Settings }

/// <summary>
/// Branded WPF main window hosting Home and Settings (and Vocabulary).
/// Closing it hides it to the tray; Dictation updates never call Show() or Activate() so it never steals focus.
/// </summary>
public partial class MainWindow : Window
{
    private const int WM_SETTINGCHANGE = 0x001A;
    private const double KeyDepressOffset = 4.0;

    internal enum BannerKind { Success, Error, Note }

    internal sealed record KeyFieldControls(
        Border Badge,
        TextBlock BadgeText,
        Border InputBorder,
        TextBlock SavedText,
        System.Windows.Controls.Button RetryButton);

    private readonly ApiKeySettings _apiKeySettings;
    private readonly VocabularyStore _vocabulary;
    private readonly Func<AppSettings> _getSettings;
    private readonly Action _onKeysSaved;
    private readonly Func<AppSettings, string?> _onSettingsChanged;
    private readonly Func<string> _getProblemReport;
    private readonly DispatcherTimer _copiedTimer;
    private readonly KeyFieldControls _deepgramControls;
    private readonly KeyFieldControls _groqControls;
    private readonly SetupView _setup;
    private readonly System.Windows.Size _pageSize;
    private HwndSource? _hwndSource;
    private HomeState? _lastState;
    private CancellationTokenSource? _keyCheckCts;
    private bool _loadingKeys;
    private bool _loadingSettings;
    private bool _loadingVocabulary;
    private int _startAtSignInUpdate;
    private bool _vocabularyUnreadable;
    private bool _vocabularyFileOverLimit;
    private bool _isDark;
    private bool _allowClose;

    public MainWindow(
        ApiKeySettings apiKeySettings,
        VocabularyStore vocabulary,
        Func<AppSettings> getSettings,
        Action onKeysSaved,
        Func<AppSettings, string?> onSettingsChanged,
        Func<string> getProblemReport)
    {
        _apiKeySettings = apiKeySettings;
        _vocabulary = vocabulary;
        _getSettings = getSettings;
        _onKeysSaved = onKeysSaved;
        _onSettingsChanged = onSettingsChanged;
        _getProblemReport = getProblemReport;
        InitializeComponent();
        VersionFooterText.Text = $"Version {ProblemLog.AppVersion()} \u00B7 Nothing is ever sent automatically";
        _copiedTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(2500) };
        _copiedTimer.Tick += (_, _) =>
        {
            _copiedTimer.Stop();
            CopiedProblemBadge.Visibility = Visibility.Collapsed;
        };
        _deepgramControls = new(DeepgramStatusBadge, DeepgramStatusText, DeepgramInputBorder, DeepgramSavedText, DeepgramRetryButton);
        _groqControls = new(GroqStatusBadge, GroqStatusText, GroqInputBorder, GroqSavedText, GroqRetryButton);
        _pageSize = new(Width, Height);
        SetupHost.Content = _setup = new SetupView(apiKeySettings, vocabulary, getSettings, onKeysSaved, onSettingsChanged);
        _setup.Finished += () =>
        {
            ShowPage(MainPage.Home);
            HomeNavButton.Focus();
        };
        StartAtSignInRow.Visibility = StartAtSignIn.IsPackaged ? Visibility.Visible : Visibility.Collapsed;
        Activated += (_, _) =>
        {
            _setup.OnWindowActivated();
            if (SettingsView.IsVisible) UpdateStartAtSignIn(); // the user may be back from changing it in Windows
        };
        ApplyTheme();
        SystemEvents.UserPreferenceChanged += OnUserPreferenceChanged;
    }

    public bool IsInSetup => SetupHost.Visibility == Visibility.Visible;

    /// <summary>Starts first-run setup, or leaves it where it is if it's already open.</summary>
    public void ShowSetup()
    {
        if (IsInSetup) return;
        ShowPage(MainPage.Home);
        NavBar.Visibility = HomeView.Visibility = Visibility.Collapsed;
        SetupHost.Visibility = Visibility.Visible;
        ResizeInPlace(new(620, Math.Min(510, SystemParameters.WorkArea.Height)));
        _setup.Start();
    }

    /// <summary>Tells setup's practice step how a Dictation ended; null means the Cleaned Text went in.</summary>
    public void ReportDictation(string? problem) => _setup.ReportDictation(problem);

    public void ShowPage(MainPage page)
    {
        if (IsInSetup)
        {
            _setup.Stop();
            SetupHost.Visibility = Visibility.Collapsed;
            NavBar.Visibility = Visibility.Visible;
            ResizeInPlace(_pageSize);
        }

        HomeNavButton.Tag = page == MainPage.Home ? "Active" : null;
        VocabularyNavButton.Tag = page == MainPage.Vocabulary ? "Active" : null;
        SettingsNavButton.Tag = page == MainPage.Settings ? "Active" : null;

        HomeView.Visibility = page == MainPage.Home ? Visibility.Visible : Visibility.Collapsed;
        VocabularyView.Visibility = page == MainPage.Vocabulary ? Visibility.Visible : Visibility.Collapsed;
        SettingsView.Visibility = page == MainPage.Settings ? Visibility.Visible : Visibility.Collapsed;

        if (page != MainPage.Settings)
        {
            CancelPendingKeyCheck();
            SetKeyCheckingState(checking: false);
        }

        if (page == MainPage.Vocabulary)
            LoadVocabulary();
        else if (page == MainPage.Settings)
            LoadSettings();
    }

    public void UpdateState(HomeState state)
    {
        if (state == _lastState)
            return;

        var previous = _lastState;
        _lastState = state;
        _setup.UpdateState(state);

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
            if (IsInSetup) ShowPage(MainPage.Home); // releases the mic; setup starts over next time if keys are missing
            return;
        }
        base.OnClosing(e);
    }

    protected override void OnClosed(EventArgs e)
    {
        _copiedTimer.Stop();
        CancelPendingKeyCheck();
        _setup.Stop();
        SystemEvents.UserPreferenceChanged -= OnUserPreferenceChanged;
        _hwndSource?.RemoveHook(WndProc);
        base.OnClosed(e);
    }

    private void ResizeInPlace(System.Windows.Size size)
    {
        if (!double.IsNaN(Left)) // NaN until first shown, when Windows centres it
        {
            var area = System.Windows.Forms.Screen.FromHandle(new WindowInteropHelper(this).Handle).WorkingArea;
            var dpi = VisualTreeHelper.GetDpi(this).DpiScaleY;
            var highest = area.Top / dpi;
            Left -= (size.Width - Width) / 2;
            Top = Math.Clamp(Top - (size.Height - Height) / 2, highest, Math.Max(highest, area.Bottom / dpi - size.Height));
        }
        Width = size.Width;
        Height = size.Height;
    }

    private void LoadVocabulary()
    {
        var saved = _vocabulary.Read();
        _vocabularyUnreadable = saved is null;
        _vocabularyFileOverLimit = saved is not null && Keyterms.TokensOverLimit(saved) > 0;

        _loadingVocabulary = true;
        try
        {
            VocabularyTextBox.Text = saved is null ? "" : string.Join(Environment.NewLine, saved);
            VocabularyTextBox.CaretIndex = VocabularyTextBox.Text.Length;
        }
        finally
        {
            _loadingVocabulary = false;
        }

        UpdateVocabularyState(showSavedConfirmation: false);
    }

    private void OnVocabularyTextChanged(object sender, TextChangedEventArgs e)
    {
        if (_loadingVocabulary)
            return;

        UpdateVocabularyState(showSavedConfirmation: false);
    }

    private void OnVocabularySaveClick(object sender, RoutedEventArgs e)
    {
        try
        {
            var over = _vocabulary.Save(VocabularyTextBox.Text);
            if (over > 0)
            {
                ShowBanner(VocabularyBanner, VocabularyBannerText, OverLimitMessage(over), BannerKind.Error);
                return;
            }

            _vocabularyUnreadable = false;
            _vocabularyFileOverLimit = false;
            UpdateVocabularyState(showSavedConfirmation: true);
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            ShowBanner(VocabularyBanner, VocabularyBannerText, $"Not saved: {ex.Message}", BannerKind.Error);
        }
    }

    private void UpdateVocabularyState(bool showSavedConfirmation)
    {
        VocabularyEmptyOverlay.Visibility = string.IsNullOrEmpty(VocabularyTextBox.Text)
            ? Visibility.Visible
            : Visibility.Collapsed;

        var terms = Keyterms.Parse(VocabularyTextBox.Text);
        var used = Keyterms.TokenCount(terms);
        var over = Keyterms.TokensOverLimit(terms);

        VocabularyCountText.Text = $"{used} / {Keyterms.MaxTokens}";
        VocabularyCountText.SetResourceReference(TextBlock.ForegroundProperty,
            over > 0 ? "ErrorBannerForegroundBrush" : "MutedTextBrush");
        VocabularyEditorBorder.SetResourceReference(Border.BorderBrushProperty,
            over > 0 ? "ErrorBorderBrush" : "InputBorderBrush");
        VocabularySaveButton.IsEnabled = over == 0;

        if (over > 0)
        {
            ShowBanner(VocabularyBanner, VocabularyBannerText, OverLimitMessage(over), BannerKind.Error);
        }
        else if (_vocabularyUnreadable)
        {
            ShowBanner(
                VocabularyBanner,
                VocabularyBannerText,
                $"Your saved Vocabulary file couldn't be read, so Dictation is using an empty list. Saving replaces the file: {_vocabulary.FilePath}",
                BannerKind.Error);
        }
        else if (_vocabularyFileOverLimit)
        {
            ShowBanner(
                VocabularyBanner,
                VocabularyBannerText,
                "Your saved Vocabulary file is too long, so Dictation is using an empty list until you save this trimmed list.",
                BannerKind.Note);
        }
        else if (showSavedConfirmation)
        {
            ShowBanner(VocabularyBanner, VocabularyBannerText, "Saved — applies on your next Dictation.", BannerKind.Success);
        }
        else
        {
            VocabularyBanner.Visibility = Visibility.Collapsed;
        }
    }

    private string OverLimitMessage(int over) => _vocabularyFileOverLimit
        ? $"Your saved Vocabulary file is too long, so Dictation is using an empty list. Remove about {over} characters and save."
        : $"List is too long to save. Remove about {over} characters so speech recognition stays reliable.";

    private void LoadSettings()
    {
        CancelPendingKeyCheck();
        var saved = _apiKeySettings.Load();
        _loadingKeys = true;
        try
        {
            DeepgramKeyBox.Password = saved?.Deepgram ?? "";
            GroqKeyBox.Password = saved?.Groq ?? "";
        }
        finally
        {
            _loadingKeys = false;
        }

        ClearKeyStatus(_deepgramControls, showSaved: saved is not null);
        ClearKeyStatus(_groqControls, showSaved: saved is not null);
        SettingsNoticeBanner.Visibility = Visibility.Collapsed;
        _copiedTimer.Stop();
        CopiedProblemBadge.Visibility = Visibility.Collapsed;

        var settings = _getSettings();
        _loadingSettings = true;
        try
        {
            RightAltRadio.IsChecked = settings.TriggerKey == TriggerKey.RightAlt;
            RightCtrlRadio.IsChecked = settings.TriggerKey == TriggerKey.RightCtrl;
            SoundsToggle.IsChecked = settings.SoundsEnabled;
        }
        finally
        {
            _loadingSettings = false;
        }
        UpdateStartAtSignIn();
    }

    private void OnStartAtSignInToggled(object sender, RoutedEventArgs e)
    {
        if (!_loadingSettings)
            UpdateStartAtSignIn(turnOn: StartAtSignInToggle.IsChecked == true);
    }

    /// <summary>Shows Windows' own setting, after changing it if <paramref name="turnOn"/> is given.</summary>
    private async void UpdateStartAtSignIn(bool? turnOn = null)
    {
        if (!StartAtSignIn.IsPackaged)
            return;

        var update = ++_startAtSignInUpdate;
        StartAtSignInDisplay display;
        try
        {
            display = StartAtSignInDisplay.From(turnOn is { } on ? await StartAtSignIn.SetAsync(on) : await StartAtSignIn.GetStateAsync());
        }
        catch (Exception ex) // whatever Windows throws, it must not end the app
        {
            Trace.WriteLine($"AFKeyboard: start at sign-in unavailable: {ex.Message}");
            display = new(StartAtSignInToggle.IsChecked == true ^ turnOn is not null, false, "Couldn't read or change this here.", true);
        }
        if (update != _startAtSignInUpdate)
            return; // a newer answer is coming

        _loadingSettings = true;
        StartAtSignInToggle.IsChecked = display.IsOn;
        _loadingSettings = false;
        StartAtSignInToggle.IsEnabled = display.CanChange;
        StartAtSignInLink.Visibility = display.LinkToWindowsSettings ? Visibility.Visible : Visibility.Collapsed;
        AutomationProperties.SetHelpText(StartAtSignInToggle, display.Text);
        if (StartAtSignInText.Text == display.Text)
            return;
        StartAtSignInText.Text = display.Text;
        RaiseLiveRegionChanged(StartAtSignInText);
    }

    private void OnOpenStartupAppsClick(object sender, RoutedEventArgs e)
    {
        try { Process.Start(new ProcessStartInfo("ms-settings:startupapps") { UseShellExecute = true })?.Dispose(); }
        catch (Win32Exception ex)
        {
            Trace.WriteLine($"AFKeyboard: couldn't open Startup Apps: {ex.Message}");
            ShowBanner(SettingsNoticeBanner, SettingsNoticeText, "Couldn't open Windows Settings. Go to Apps > Startup.", BannerKind.Error);
        }
    }

    private void OnTriggerKeyChecked(object sender, RoutedEventArgs e)
    {
        if (_loadingSettings)
            return;

        var key = ReferenceEquals(sender, RightCtrlRadio) ? TriggerKey.RightCtrl : TriggerKey.RightAlt;
        ApplySettingsChange(_getSettings() with { TriggerKey = key });
    }

    private void OnSoundsToggled(object sender, RoutedEventArgs e)
    {
        if (_loadingSettings)
            return;

        ApplySettingsChange(_getSettings() with { SoundsEnabled = SoundsToggle.IsChecked == true });
    }

    private void OnCopyProblemDetailsClick(object sender, RoutedEventArgs e)
    {
        try
        {
            Inserter.Copy(_getProblemReport());
            SettingsNoticeBanner.Visibility = Visibility.Collapsed;
            CopiedProblemBadge.Visibility = Visibility.Visible;
            RaiseLiveRegionChanged(CopiedProblemText);
            _copiedTimer.Stop();
            _copiedTimer.Start();
        }
        catch (ExternalException)
        {
            _copiedTimer.Stop();
            CopiedProblemBadge.Visibility = Visibility.Collapsed;
            ShowBanner(SettingsNoticeBanner, SettingsNoticeText, "Couldn't copy problem details — another app is using the clipboard.", BannerKind.Error);
        }
    }

    private void ApplySettingsChange(AppSettings updated)
    {
        var error = _onSettingsChanged(updated);
        if (error is not null)
            ShowBanner(SettingsNoticeBanner, SettingsNoticeText, error, BannerKind.Error);
        else
            SettingsNoticeBanner.Visibility = Visibility.Collapsed;
    }

    private async void OnCheckAndSaveKeysClick(object sender, RoutedEventArgs e)
    {
        CancelPendingKeyCheck();
        var cts = _keyCheckCts = new CancellationTokenSource();

        SetKeyCheckingState(checking: true);
        SettingsNoticeBanner.Visibility = Visibility.Collapsed;

        try
        {
            var hadPreviousKeys = _apiKeySettings.Load() is not null;
            var result = await _apiKeySettings.CheckAndSaveAsync(DeepgramKeyBox.Password, GroqKeyBox.Password, cts.Token);
            if (cts.IsCancellationRequested)
                return;

            ApplyKeyDisplay(result.Deepgram, result.Saved, _deepgramControls);
            ApplyKeyDisplay(result.Groq, result.Saved, _groqControls);

            if (result.Saved)
            {
                _onKeysSaved();
                ShowBanner(SettingsNoticeBanner, SettingsNoticeText, "Both API keys were accepted and saved.", BannerKind.Success);
            }
            else
            {
                var kept = hadPreviousKeys ? " Your previous keys are still saved." : "";
                var unreachable = result.Deepgram.Status == KeyCheckStatus.Unreachable || result.Groq.Status == KeyCheckStatus.Unreachable;
                var message = unreachable
                    ? $"Couldn't check one or more keys — check your connection and try again.{kept}"
                    : $"Not saved — fix the rejected key and try again.{kept}";
                ShowBanner(SettingsNoticeBanner, SettingsNoticeText, message, unreachable ? BannerKind.Note : BannerKind.Error);
            }
        }
        catch (OperationCanceledException)
        {
            // Window closed, navigated away, or user edited a key mid-check.
        }
        finally
        {
            if (_keyCheckCts == cts)
                SetKeyCheckingState(checking: false);
        }
    }

    private void OnApiKeyPasswordChanged(object sender, RoutedEventArgs e)
    {
        if (_loadingKeys)
            return;

        CancelPendingKeyCheck();
        SetKeyCheckingState(checking: false);

        if (ReferenceEquals(sender, DeepgramKeyBox))
            ClearKeyStatus(_deepgramControls, showSaved: false);
        else if (ReferenceEquals(sender, GroqKeyBox))
            ClearKeyStatus(_groqControls, showSaved: false);

        SettingsNoticeBanner.Visibility = Visibility.Collapsed;
    }

    private void CancelPendingKeyCheck()
    {
        _keyCheckCts?.Cancel();
        _keyCheckCts?.Dispose();
        _keyCheckCts = null;
    }

    private void SetKeyCheckingState(bool checking)
    {
        CheckAndSaveButton.IsEnabled = !checking;
        CheckAndSaveButton.Content = checking ? "Checking..." : "Check & Save";
        DeepgramRetryButton.IsEnabled = !checking;
        GroqRetryButton.IsEnabled = !checking;
    }

    internal static void ApplyKeyDisplay(KeyCheckDisplay display, bool saved, KeyFieldControls controls)
    {
        controls.Badge.Visibility = Visibility.Visible;
        switch (display.Status)
        {
            case KeyCheckStatus.Accepted:
                controls.BadgeText.Text = $"\u2713 {display.Label}";
                controls.Badge.SetResourceReference(Border.BackgroundProperty, "SuccessBadgeBackgroundBrush");
                controls.BadgeText.SetResourceReference(TextBlock.ForegroundProperty, "SuccessBadgeForegroundBrush");
                controls.InputBorder.SetResourceReference(Border.BorderBrushProperty, "InputBorderBrush");
                break;
            case KeyCheckStatus.Rejected:
                controls.BadgeText.Text = $"\u2715 {display.Label}";
                controls.Badge.SetResourceReference(Border.BackgroundProperty, "ErrorBannerBackgroundBrush");
                controls.BadgeText.SetResourceReference(TextBlock.ForegroundProperty, "ErrorBannerForegroundBrush");
                controls.InputBorder.SetResourceReference(Border.BorderBrushProperty, "ErrorBorderBrush");
                break;
            case KeyCheckStatus.Unreachable:
                controls.BadgeText.Text = display.Label;
                controls.Badge.SetResourceReference(Border.BackgroundProperty, "NoteBadgeBackgroundBrush");
                controls.BadgeText.SetResourceReference(TextBlock.ForegroundProperty, "NoteBadgeForegroundBrush");
                controls.InputBorder.SetResourceReference(Border.BorderBrushProperty, "NoteBadgeForegroundBrush");
                break;
        }

        controls.SavedText.Visibility = saved && display.Status == KeyCheckStatus.Accepted ? Visibility.Visible : Visibility.Collapsed;
        controls.RetryButton.Visibility = display.CanRetry ? Visibility.Visible : Visibility.Collapsed;
        RaiseLiveRegionChanged(controls.BadgeText);
    }

    internal static void ClearKeyStatus(KeyFieldControls controls, bool showSaved)
    {
        controls.Badge.Visibility = Visibility.Collapsed;
        controls.InputBorder.SetResourceReference(Border.BorderBrushProperty, "InputBorderBrush");
        controls.SavedText.Visibility = showSaved ? Visibility.Visible : Visibility.Collapsed;
        controls.RetryButton.Visibility = Visibility.Collapsed;
    }

    internal static void ShowBanner(Border banner, TextBlock textBlock, string message, BannerKind kind)
    {
        textBlock.Text = message;
        banner.Visibility = Visibility.Visible;
        var (bg, fg) = kind switch
        {
            BannerKind.Success => ("SuccessBadgeBackgroundBrush", "SuccessBadgeForegroundBrush"),
            BannerKind.Error => ("ErrorBannerBackgroundBrush", "ErrorBannerForegroundBrush"),
            BannerKind.Note => ("NoteBadgeBackgroundBrush", "NoteBadgeForegroundBrush"),
            _ => throw new ArgumentOutOfRangeException(nameof(kind), kind, null),
        };
        banner.SetResourceReference(Border.BackgroundProperty, bg);
        banner.SetResourceReference(Border.BorderBrushProperty, fg);
        textBlock.SetResourceReference(TextBlock.ForegroundProperty, fg);
        RaiseLiveRegionChanged(textBlock);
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

    internal static void RaiseLiveRegionChanged(UIElement element)
    {
        if (UIElementAutomationPeer.CreatePeerForElement(element) is { } peer)
            peer.RaiseAutomationEvent(AutomationEvents.LiveRegionChanged);
    }

    private void OnHomeClick(object sender, RoutedEventArgs e) => ShowPage(MainPage.Home);

    private void OnVocabularyClick(object sender, RoutedEventArgs e) => ShowPage(MainPage.Vocabulary);

    private void OnSettingsClick(object sender, RoutedEventArgs e) => ShowPage(MainPage.Settings);

    private void OnRunSetupClick(object sender, RoutedEventArgs e) => ShowSetup();

    private void OnCloseClick(object sender, RoutedEventArgs e) => Close();
}
