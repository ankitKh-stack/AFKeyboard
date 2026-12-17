using System.ComponentModel;
using System.Diagnostics;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Controls;
using System.Windows.Navigation;
using System.Windows.Shapes;
using System.Windows.Threading;
using AFKeyboard.Audio;
using AFKeyboard.Feedback;
using AFKeyboard.Pipeline;
using AFKeyboard.Settings;
using AFKeyboard.Trigger;

namespace AFKeyboard.UI;

/// <summary>First-run setup, shown inside <see cref="MainWindow"/> in place of its pages.</summary>
public partial class SetupView : System.Windows.Controls.UserControl
{
    private const int MeterSegments = 18;

    private readonly ApiKeySettings _apiKeySettings;
    private readonly VocabularyStore _vocabulary;
    private readonly Func<AppSettings> _getSettings;
    private readonly Action _onKeysSaved;
    private readonly Func<AppSettings, string?> _onSettingsChanged;
    private readonly MainWindow.KeyFieldControls _deepgram, _groq;
    private readonly DispatcherTimer _meterTimer = new() { Interval = TimeSpan.FromMilliseconds(50) };
    private SetupStep _step;
    private CancellationTokenSource? _keyCheck;
    private Recorder? _mic;
    private bool _heard;

    /// <summary>The user pressed Finish Setup.</summary>
    public event Action? Finished;

    public SetupView(
        ApiKeySettings apiKeySettings,
        VocabularyStore vocabulary,
        Func<AppSettings> getSettings,
        Action onKeysSaved,
        Func<AppSettings, string?> onSettingsChanged)
    {
        _apiKeySettings = apiKeySettings;
        _vocabulary = vocabulary;
        _getSettings = getSettings;
        _onKeysSaved = onKeysSaved;
        _onSettingsChanged = onSettingsChanged;
        InitializeComponent();
        _deepgram = new(DeepgramBadge, DeepgramBadgeText, DeepgramInputBorder, DeepgramSavedText, DeepgramRetryButton);
        _groq = new(GroqBadge, GroqBadgeText, GroqInputBorder, GroqSavedText, GroqRetryButton);
        for (var i = 0; i < MeterSegments; i++)
            Meter.Children.Add(new Border { CornerRadius = new CornerRadius(3), Margin = new Thickness(1.5, 0, 1.5, 0) });
        _meterTimer.Tick += (_, _) => UpdateMeter();
    }

    public void Start()
    {
        PracticeBox.Clear();
        GoTo(SetupStep.Keys);
    }

    /// <summary>Ends whatever the current step has running: a key check or the mic.</summary>
    public void Stop()
    {
        CancelKeyCheck();
        StopMeter();
    }

    /// <summary>The user may be back from fixing the mic in Windows Settings, which a running capture wouldn't notice.</summary>
    public void OnWindowActivated()
    {
        if (_mic is not null) StartMeter();
    }

    public void UpdateState(HomeState state)
    {
        PracticeKeyRun.Text = PracticeKeyText.Text = state.KeyLabel;
        AutomationProperties.SetHelpText(PracticeBox, $"Hold {state.KeyLabel}, say a sentence, and let go.");
        PracticeKeyTransform.Y = state.IsKeyPressed ? 3 : 0;
        PracticeLed.SetResourceReference(Shape.FillProperty, state.IsListening ? "ListeningLedBrush" : "IdleLedBrush");
        PracticeLedGlow.Opacity = state.IsListening ? 0.65 : 0;
        PracticeStateText.Text = state.IsListening ? "Listening..." : "Ready";

        if (state.IsListening && _step == SetupStep.Practice && IsVisible)
        {
            FooterText.Text = "";
            if (Window.GetWindow(this) is { IsActive: true })
                PracticeBox.Focus(); // the text goes in where focus is, which may still be on a button
        }
    }

    /// <summary>How the practice Dictation went; null means the Cleaned Text went in. Said here too, because a screen reader can't read the pill.</summary>
    public void ReportDictation(string? problem)
    {
        if (_step != SetupStep.Practice || !IsVisible) return;
        if (problem is null && (PracticeBox.Text.Length == 0 || Window.GetWindow(this) is not { IsActive: true })) return; // it went into another app
        if (problem is null)
            SetFooter("✓ Practice Dictation inserted", "SuccessBadgeForegroundBrush");
        else
            SetFooter($"✕ {problem}", "ErrorBannerForegroundBrush");
        MainWindow.RaiseLiveRegionChanged(FooterText);
    }

    private void GoTo(SetupStep step)
    {
        Stop();
        _step = step;
        var page = SetupPage.For(step);
        FrameworkElement[] steps = [KeysStep, MicrophoneStep, TriggerKeyStep, VocabularyStep, PracticeStep];

        HeadingText.Text = page.Heading;
        StepText.Text = $"Step {(int)step + 1} of {steps.Length}";
        AutomationProperties.SetName(HeadingText, $"{StepText.Text}: {page.Heading}");
        for (var i = 0; i < steps.Length; i++)
        {
            steps[i].Visibility = i == (int)step ? Visibility.Visible : Visibility.Collapsed;
            var bar = (Border)ProgressBars.Children[i];
            bar.Width = i == (int)step ? 34 : 22;
            bar.SetResourceReference(Border.BackgroundProperty, i <= (int)step ? "PrimaryInkBrush" : "IdleLedBrush");
        }

        PrimaryButton.Content = page.PrimaryLabel;
        PrimaryButton.IsEnabled = true;
        BackButton.Visibility = page.CanGoBack ? Visibility.Visible : Visibility.Collapsed;
        SkipButton.Content = page.SkipLabel;
        SkipButton.Visibility = page.SkipLabel is null ? Visibility.Collapsed : Visibility.Visible;
        SetFooter(step == SetupStep.Keys ? "Required to continue" : "", "MutedTextBrush");
        NoticeBanner.Visibility = Visibility.Collapsed;

        UIElement focus = PrimaryButton;
        switch (step)
        {
            case SetupStep.Keys:
                var saved = _apiKeySettings.Load();
                DeepgramKeyBox.Password = saved?.Deepgram ?? "";
                GroqKeyBox.Password = saved?.Groq ?? "";
                MainWindow.ClearKeyStatus(_deepgram, showSaved: saved is not null);
                MainWindow.ClearKeyStatus(_groq, showSaved: saved is not null);
                UpdateKeyButtons();
                focus = DeepgramKeyBox;
                break;
            case SetupStep.Microphone:
                AutomationProperties.SetName(HeadingText, $"{StepText.Text}: {page.Heading}. Say a few words.");
                StartMeter();
                break;
            case SetupStep.TriggerKey:
                var choice = _getSettings().TriggerKey == TriggerKey.RightCtrl ? RightCtrlChoice : RightAltChoice;
                choice.IsChecked = true;
                focus = choice;
                break;
            case SetupStep.Vocabulary:
                var terms = _vocabulary.Read();
                VocabularyBox.Text = string.Join(Environment.NewLine, terms ?? []);
                VocabularyBox.CaretIndex = VocabularyBox.Text.Length;
                if (terms is null) ShowError("Your saved Vocabulary file couldn't be read. Saving replaces it; skipping keeps it.");
                focus = VocabularyBox;
                break;
            case SetupStep.Practice:
                focus = PracticeBox;
                break;
        }

        // Later, because on the first launch the window isn't shown yet.
        Dispatcher.BeginInvoke(DispatcherPriority.Input, () =>
        {
            if (_step != step) return;
            focus.Focus();
            MainWindow.RaiseLiveRegionChanged(HeadingText);
        });
    }

    private async void OnPrimaryClick(object sender, RoutedEventArgs e)
    {
        switch (_step)
        {
            case SetupStep.Keys:
                if (!await CheckKeysAsync()) return;
                break;
            case SetupStep.TriggerKey:
                var key = RightCtrlChoice.IsChecked == true ? TriggerKey.RightCtrl : TriggerKey.RightAlt;
                if (key != _getSettings().TriggerKey && _onSettingsChanged(_getSettings() with { TriggerKey = key }) is { } error)
                {
                    ShowError(error);
                    return;
                }
                break;
            case SetupStep.Vocabulary:
                if (!SaveVocabulary()) return;
                break;
            case SetupStep.Practice:
                Finished?.Invoke();
                return;
        }
        GoTo(_step + 1);
    }

    private void OnBackClick(object sender, RoutedEventArgs e) => GoTo(_step - 1);

    private void OnSkipClick(object sender, RoutedEventArgs e) => GoTo(_step + 1);

    private void OnCloseClick(object sender, RoutedEventArgs e) => Window.GetWindow(this)?.Close();

    private void OnLinkClick(object sender, RequestNavigateEventArgs e)
    {
        e.Handled = true;
        try { Process.Start(new ProcessStartInfo(e.Uri.AbsoluteUri) { UseShellExecute = true })?.Dispose(); }
        catch (Win32Exception ex)
        {
            Trace.WriteLine($"AFKeyboard: couldn't open {e.Uri}: {ex.Message}");
            ShowError($"Couldn't open {e.Uri}");
        }
    }

    /// <summary>True once both keys are accepted and saved. Otherwise the fields say what's wrong.</summary>
    private async Task<bool> CheckKeysAsync()
    {
        var keys = new ApiKeys(DeepgramKeyBox.Password.Trim(), GroqKeyBox.Password.Trim());
        if (_apiKeySettings.Load() == keys) return true; // came back here with keys that already passed

        CancelKeyCheck();
        var check = _keyCheck = new CancellationTokenSource();
        NoticeBanner.Visibility = Visibility.Collapsed;
        UpdateKeyButtons();
        ApiKeySaveResult result;
        try
        {
            result = await _apiKeySettings.CheckAndSaveAsync(keys.Deepgram, keys.Groq, check.Token);
        }
        catch (OperationCanceledException)
        {
            return false; // a key was edited, or setup closed, mid-check
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            ShowError($"Your keys were accepted but couldn't be saved: {ex.Message}");
            return false;
        }
        finally
        {
            if (_keyCheck == check)
            {
                _keyCheck = null;
                UpdateKeyButtons();
            }
        }

        if (result.Saved) _onKeysSaved();
        if (check.IsCancellationRequested) return false;
        if (result.Saved) return true;

        ShowKeyResult(result.Deepgram, _deepgram);
        ShowKeyResult(result.Groq, _groq);
        (result.Deepgram.Status == KeyCheckStatus.Accepted ? GroqKeyBox : DeepgramKeyBox).Focus();
        return false;
    }

    private static void ShowKeyResult(KeyCheckDisplay display, MainWindow.KeyFieldControls controls) =>
        MainWindow.ApplyKeyDisplay(
            display.Status == KeyCheckStatus.Unreachable ? display with { Label = "Couldn't check · No internet" } : display,
            saved: false,
            controls);

    private void OnKeyChanged(object sender, RoutedEventArgs e)
    {
        CancelKeyCheck();
        MainWindow.ClearKeyStatus(ReferenceEquals(sender, DeepgramKeyBox) ? _deepgram : _groq, showSaved: false);
    }

    private void CancelKeyCheck()
    {
        _keyCheck?.Cancel();
        _keyCheck = null;
        if (_step == SetupStep.Keys) UpdateKeyButtons();
    }

    private void UpdateKeyButtons()
    {
        var checking = _keyCheck is not null;
        PrimaryButton.Content = checking ? "Checking..." : SetupPage.For(SetupStep.Keys).PrimaryLabel;
        PrimaryButton.IsEnabled = DeepgramRetryButton.IsEnabled = GroqRetryButton.IsEnabled =
            !checking && DeepgramKeyBox.Password.Trim() != "" && GroqKeyBox.Password.Trim() != "";
    }

    private void StartMeter()
    {
        StopMeter();
        _heard = false;
        SetHearing("Waiting for sound", "NoteBadgeBackgroundBrush", "NoteBadgeForegroundBrush");
        _mic = new Recorder();
        _mic.Start(keepAudio: false);
        UpdateMeter();
        _meterTimer.Start();
    }

    private void StopMeter()
    {
        _meterTimer.Stop();
        if (_mic is { } mic) _ = StopAsync(mic);
        _mic = null;

        static async Task StopAsync(Recorder mic)
        {
            try { await mic.StopAsync(); }
            catch (Exception e) { Trace.WriteLine($"AFKeyboard: setup mic check failed: {e.Message}"); }
        }
    }

    private void UpdateMeter()
    {
        var level = _mic!.Level;
        var lit = (int)Math.Round(Pill.LevelToBar(level) * MeterSegments);
        for (var i = 0; i < MeterSegments; i++)
            ((Border)Meter.Children[i]).SetResourceReference(Border.BackgroundProperty, i < lit ? "PrimaryInkBrush" : "InputBorderBrush");

        if (_heard || level <= SilenceCheck.Threshold) return;
        _heard = true; // stays on, so a screen reader hears it once and not after every pause
        SetHearing("Hearing you", "SuccessBadgeBackgroundBrush", "SuccessBadgeForegroundBrush");
        MainWindow.RaiseLiveRegionChanged(HearingBadgeText);
    }

    private void SetHearing(string text, string background, string foreground)
    {
        HearingBadgeText.Text = text;
        HearingBadge.SetResourceReference(Border.BackgroundProperty, background);
        HearingBadgeText.SetResourceReference(TextBlock.ForegroundProperty, foreground);
    }

    private void OnVocabularyChanged(object sender, TextChangedEventArgs e) =>
        VocabularyPlaceholder.Visibility = VocabularyBox.Text.Length == 0 ? Visibility.Visible : Visibility.Collapsed;

    private bool SaveVocabulary()
    {
        try
        {
            var over = _vocabulary.Save(VocabularyBox.Text);
            if (over == 0) return true;
            ShowError($"List is too long to save. Remove about {over} characters so speech recognition stays reliable.");
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException)
        {
            ShowError($"Not saved: {e.Message}");
        }
        return false;
    }

    private void ShowError(string message)
    {
        MainWindow.ShowBanner(NoticeBanner, NoticeText, message, MainWindow.BannerKind.Error);
        NoticeBanner.BringIntoView();
    }

    private void SetFooter(string text, string brush)
    {
        FooterText.Text = text;
        FooterText.SetResourceReference(TextBlock.ForegroundProperty, brush);
    }
}
