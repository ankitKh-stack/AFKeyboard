using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Media;
using Microsoft.Win32;
using MediaColor = System.Windows.Media.Color;

namespace AFKeyboard.UI;

/// <summary>
/// Canonical Light (Grey) and Dark (Charcoal) color tokens from docs/mockups/README.md,
/// following Windows' AppsUseLightTheme setting live.
/// </summary>
internal static class AppTheme
{
    private const string PersonalizeKey = @"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize";
    private const int DWMWA_USE_IMMERSIVE_DARK_MODE = 20;
    private const int DWMWA_WINDOW_CORNER_PREFERENCE = 33;
    private const int DWMWCP_ROUND = 2;

    private sealed record Palette(
        MediaColor WindowBackground,
        MediaColor WindowBorder,
        MediaColor Surface,
        MediaColor CardBackground,
        MediaColor InputBackground,
        MediaColor InputBorder,
        MediaColor KeyBase,
        MediaColor KeyEdge,
        MediaColor PrimaryInk,
        MediaColor MutedText,
        MediaColor ListeningLed,
        MediaColor IdleLed,
        MediaColor FocusOutline,
        MediaColor BadgeBackground,
        MediaColor BadgeBorder,
        MediaColor PrimaryButtonBackground,
        MediaColor PrimaryButtonForeground,
        MediaColor PrimaryButtonHover,
        MediaColor SecondaryButtonBackground,
        MediaColor SecondaryButtonHover,
        MediaColor NavHover,
        MediaColor SuccessBadgeBackground,
        MediaColor SuccessBadgeForeground,
        MediaColor ErrorBannerBackground,
        MediaColor ErrorBannerForeground,
        MediaColor ErrorBorder,
        MediaColor NoteBadgeBackground,
        MediaColor NoteBadgeForeground);

    private static readonly Palette Light = new(
        WindowBackground: Rgb(0xE4, 0xE7, 0xEA),
        WindowBorder: Rgb(0xC2, 0xC8, 0xCF),
        Surface: Rgb(0xF6, 0xF7, 0xF8),
        CardBackground: Rgb(0xF6, 0xF7, 0xF8),
        InputBackground: Rgb(0xFF, 0xFF, 0xFF),
        InputBorder: Rgb(0xCD, 0xD2, 0xD7),
        KeyBase: Rgb(0xCD, 0xD2, 0xD7),
        KeyEdge: Rgb(0xB3, 0xBA, 0xC1),
        PrimaryInk: Rgb(0x23, 0x28, 0x2D),
        MutedText: Rgb(0x52, 0x5B, 0x64),
        ListeningLed: Rgb(0xE5, 0x4D, 0x12),
        IdleLed: Rgb(0xC2, 0xC8, 0xCF),
        FocusOutline: Rgb(0x1F, 0x24, 0x28),
        BadgeBackground: Rgb(0xF6, 0xF7, 0xF8),
        BadgeBorder: Rgb(0xCD, 0xD2, 0xD7),
        PrimaryButtonBackground: Rgb(0x1F, 0x24, 0x28),
        PrimaryButtonForeground: Rgb(0xF6, 0xF7, 0xF8),
        PrimaryButtonHover: Rgb(0x34, 0x3A, 0x3F),
        SecondaryButtonBackground: Rgb(0xE4, 0xE7, 0xEA),
        SecondaryButtonHover: Rgb(0xD6, 0xDB, 0xE0),
        NavHover: Rgb(0xD6, 0xDB, 0xE0),
        SuccessBadgeBackground: Rgb(0xE3, 0xF3, 0xE8),
        SuccessBadgeForeground: Rgb(0x16, 0x65, 0x34),
        ErrorBannerBackground: Rgb(0xFD, 0xEC, 0xEC),
        ErrorBannerForeground: Rgb(0xB4, 0x23, 0x18),
        ErrorBorder: Rgb(0xB4, 0x23, 0x18),
        NoteBadgeBackground: Rgb(0xDD, 0xE7, 0xF2),
        NoteBadgeForeground: Rgb(0x1E, 0x3A, 0x5F));

    private static readonly Palette Dark = new(
        WindowBackground: Rgb(0x20, 0x24, 0x27),
        WindowBorder: Rgb(0x34, 0x3A, 0x3F),
        Surface: Rgb(0x34, 0x3A, 0x3F),
        CardBackground: Rgb(0x2B, 0x30, 0x35),
        InputBackground: Rgb(0x20, 0x24, 0x27),
        InputBorder: Rgb(0x3D, 0x44, 0x4B),
        KeyBase: Rgb(0x11, 0x14, 0x16),
        KeyEdge: Rgb(0x00, 0x00, 0x00),
        PrimaryInk: Rgb(0xF0, 0xF2, 0xF3),
        MutedText: Rgb(0xAD, 0xB5, 0xBC),
        ListeningLed: Rgb(0xFF, 0x6A, 0x2B),
        IdleLed: Rgb(0x4A, 0x52, 0x59),
        FocusOutline: Rgb(0xF0, 0xF2, 0xF3),
        BadgeBackground: Rgb(0x2B, 0x30, 0x35),
        BadgeBorder: Rgb(0x3D, 0x44, 0x4B),
        PrimaryButtonBackground: Rgb(0xF0, 0xF2, 0xF3),
        PrimaryButtonForeground: Rgb(0x20, 0x24, 0x27),
        PrimaryButtonHover: Rgb(0xDD, 0xE1, 0xE4),
        SecondaryButtonBackground: Rgb(0x34, 0x3A, 0x3F),
        SecondaryButtonHover: Rgb(0x41, 0x48, 0x4F),
        NavHover: Rgb(0x2B, 0x30, 0x35),
        SuccessBadgeBackground: Rgb(0x17, 0x35, 0x24),
        SuccessBadgeForeground: Rgb(0x6E, 0xE7, 0xA0),
        ErrorBannerBackground: Rgb(0x3B, 0x1B, 0x1D),
        ErrorBannerForeground: Rgb(0xFF, 0x94, 0x94),
        ErrorBorder: Rgb(0xC4, 0x2B, 0x2B),
        NoteBadgeBackground: Rgb(0x24, 0x34, 0x47),
        NoteBadgeForeground: Rgb(0xD6, 0xE6, 0xF7));

    public static bool IsWindowsDarkMode()
    {
        try
        {
            using var key = Registry.CurrentUser.OpenSubKey(PersonalizeKey);
            return key?.GetValue("AppsUseLightTheme") is int value && value == 0;
        }
        catch
        {
            return false;
        }
    }

    public static void Apply(ResourceDictionary resources, bool dark)
    {
        var p = dark ? Dark : Light;
        SetBrush(resources, "WindowBackgroundBrush", p.WindowBackground);
        SetBrush(resources, "WindowBorderBrush", p.WindowBorder);
        SetBrush(resources, "SurfaceBrush", p.Surface);
        SetBrush(resources, "CardBackgroundBrush", p.CardBackground);
        SetBrush(resources, "InputBackgroundBrush", p.InputBackground);
        SetBrush(resources, "InputBorderBrush", p.InputBorder);
        SetBrush(resources, "KeyBaseBrush", p.KeyBase);
        SetBrush(resources, "KeyEdgeBrush", p.KeyEdge);
        SetBrush(resources, "PrimaryInkBrush", p.PrimaryInk);
        SetBrush(resources, "MutedTextBrush", p.MutedText);
        SetBrush(resources, "ListeningLedBrush", p.ListeningLed);
        resources["ListeningLedColor"] = p.ListeningLed;
        SetBrush(resources, "IdleLedBrush", p.IdleLed);
        SetBrush(resources, "FocusOutlineBrush", p.FocusOutline);
        SetBrush(resources, "BadgeBackgroundBrush", p.BadgeBackground);
        SetBrush(resources, "BadgeBorderBrush", p.BadgeBorder);
        SetBrush(resources, "PrimaryButtonBackgroundBrush", p.PrimaryButtonBackground);
        SetBrush(resources, "PrimaryButtonForegroundBrush", p.PrimaryButtonForeground);
        SetBrush(resources, "PrimaryButtonHoverBrush", p.PrimaryButtonHover);
        SetBrush(resources, "SecondaryButtonBackgroundBrush", p.SecondaryButtonBackground);
        SetBrush(resources, "SecondaryButtonHoverBrush", p.SecondaryButtonHover);
        SetBrush(resources, "NavHoverBrush", p.NavHover);
        SetBrush(resources, "SuccessBadgeBackgroundBrush", p.SuccessBadgeBackground);
        SetBrush(resources, "SuccessBadgeForegroundBrush", p.SuccessBadgeForeground);
        SetBrush(resources, "ErrorBannerBackgroundBrush", p.ErrorBannerBackground);
        SetBrush(resources, "ErrorBannerForegroundBrush", p.ErrorBannerForeground);
        SetBrush(resources, "ErrorBorderBrush", p.ErrorBorder);
        SetBrush(resources, "NoteBadgeBackgroundBrush", p.NoteBadgeBackground);
        SetBrush(resources, "NoteBadgeForegroundBrush", p.NoteBadgeForeground);
    }

    public static void ApplyWindowFrame(nint hwnd, bool dark)
    {
        if (hwnd == 0) return;
        int darkValue = dark ? 1 : 0;
        _ = DwmSetWindowAttribute(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE, ref darkValue, sizeof(int));
        int roundValue = DWMWCP_ROUND;
        _ = DwmSetWindowAttribute(hwnd, DWMWA_WINDOW_CORNER_PREFERENCE, ref roundValue, sizeof(int));
    }

    private static MediaColor Rgb(byte r, byte g, byte b) => MediaColor.FromRgb(r, g, b);

    private static void SetBrush(ResourceDictionary resources, string key, MediaColor color)
    {
        var brush = new SolidColorBrush(color);
        brush.Freeze();
        resources[key] = brush;
    }

    [DllImport("dwmapi.dll")]
    private static extern int DwmSetWindowAttribute(nint hwnd, int attr, ref int attrValue, int attrSize);
}
