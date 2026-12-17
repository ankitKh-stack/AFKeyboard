namespace AFKeyboard;

/// <summary>Parsed command-line launch flags.</summary>
public readonly record struct LaunchOptions(bool StartInTray)
{
    public const string StartupArgument = "--startup";

    public static LaunchOptions Parse(string[] args) =>
        new(StartInTray: args.Any(a => string.Equals(a, StartupArgument, StringComparison.OrdinalIgnoreCase)));
}
