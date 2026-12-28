using System.Diagnostics;
using System.Runtime.InteropServices;
using AFKeyboard.Insertion;

#pragma warning disable WFDEV005 // GetData reads what a pasting app sees; TryGetData needs a type resolver for the raw streams

namespace AFKeyboard.Tests;

public sealed class InserterTests
{
    [Fact]
    public void The_pasted_text_has_line_breaks_as_spaces_and_stays_out_of_clipboard_history()
    {
        var data = Inserter.PasteData("a\r\nb\n😀");

        Assert.Equal("a b 😀 ", data.GetData(DataFormats.UnicodeText));
        foreach (var format in new[] { "CanIncludeInClipboardHistory", "CanUploadToCloudClipboard" })
            Assert.Equal(new byte[4], ((MemoryStream)data.GetData(format)!).ToArray()); // DWORD 0 = not allowed
        Assert.True(data.GetDataPresent("ExcludeClipboardContentFromMonitorProcessing"));
    }

    [Fact]
    public void Two_Dictations_pasted_in_a_row_have_a_space_between_them()
    {
        var pasted = string.Concat(new[] { "First one.", "Second one." }.Select(text => Inserter.PasteData(text).GetData(DataFormats.UnicodeText)));

        Assert.Equal("First one. Second one. ", pasted);
    }

    [Fact]
    public void Paste_is_a_plain_Ctrl_V_key_down_and_up()
    {
        var inputs = Inserter.CtrlV();

        Assert.Equal(new (ushort, bool)[] { (0x11, false), (0x56, false), (0x56, true), (0x11, true) },
            inputs.Select(i => (i.Keyboard.Vk, (i.Keyboard.Flags & Inserter.KEYEVENTF_KEYUP) != 0)));
        Assert.All(inputs, i => Assert.Equal(Inserter.INPUT_KEYBOARD, i.Type));
    }

    [Fact]
    public void A_snapshot_copies_every_format_the_clipboard_held()
    {
        var original = new DataObject();
        original.SetData(DataFormats.UnicodeText, "kept");
        original.SetData("Custom", new MemoryStream([1, 2, 3]));

        var snapshot = Inserter.Snapshot(original);

        Assert.Equal("kept", snapshot.GetData(DataFormats.UnicodeText));
        Assert.Equal(new byte[] { 1, 2, 3 }, ((MemoryStream)snapshot.GetData("Custom")!).ToArray());
    }

    [Theory]
    [InlineData(7, 7, false, InsertionOutcome.Pasted)]
    [InlineData(7, 8, false, InsertionOutcome.WindowChanged)]
    [InlineData(7, 8, true, InsertionOutcome.WindowChanged)]
    [InlineData(7, 7, true, InsertionOutcome.Blocked)]
    [InlineData(0, 0, false, InsertionOutcome.WindowChanged)] // no window had focus, so there is nowhere to paste
    public void Text_is_only_pasted_into_the_window_focused_at_release_and_never_an_elevated_one(int target, int foreground, bool elevated, InsertionOutcome expected)
    {
        Assert.Equal(expected, Inserter.Decide(target, foreground, elevated));
    }

    [Fact]
    public void A_process_above_our_integrity_level_is_elevated_and_our_own_is_not()
    {
        Assert.False(Inserter.IsElevated((uint)Environment.ProcessId));
        Assert.True(Inserter.IsElevated((uint)Process.GetProcessesByName("winlogon")[0].Id)); // runs as SYSTEM
    }

    [Fact]
    public void INPUT_matches_the_Win32_layout_so_SendInput_accepts_it()
    {
        Assert.Equal(Environment.Is64BitProcess ? 40 : 28, Marshal.SizeOf<Inserter.INPUT>());
    }
}
