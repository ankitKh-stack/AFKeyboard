using System.Runtime.InteropServices;
using AFKeyboard.Insertion;

namespace AFKeyboard.Tests;

public sealed class TyperTests
{
    [Fact]
    public void Each_UTF16_unit_becomes_a_Unicode_key_down_and_up_with_line_breaks_as_spaces()
    {
        var inputs = Typer.BuildInputs("a\r\nb\n😀");

        var expected = new (char Unit, bool Up)[]
        {
            ('a', false), ('a', true), (' ', false), (' ', true), ('b', false), ('b', true),
            (' ', false), (' ', true), ('\uD83D', false), ('\uD83D', true), ('\uDE00', false), ('\uDE00', true),
        };
        Assert.Equal(expected, inputs.Select(i => ((char)i.Keyboard.Scan, (i.Keyboard.Flags & Typer.KEYEVENTF_KEYUP) != 0)));
        Assert.All(inputs, i =>
        {
            Assert.Equal(Typer.INPUT_KEYBOARD, i.Type);
            Assert.Equal(0, i.Keyboard.Vk);
            Assert.NotEqual(0u, i.Keyboard.Flags & Typer.KEYEVENTF_UNICODE);
        });
    }

    [Fact]
    public void INPUT_matches_the_Win32_layout_so_SendInput_accepts_it()
    {
        Assert.Equal(Environment.Is64BitProcess ? 40 : 28, Marshal.SizeOf<Typer.INPUT>());
    }
}
