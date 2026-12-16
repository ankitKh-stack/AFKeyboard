using AFKeyboard.Pipeline;
using AFKeyboard.Settings;

namespace AFKeyboard;

/// <summary>Edits the Vocabulary: one name or word per line.</summary>
internal sealed class VocabularyForm : Form
{
    private readonly VocabularyStore _store;
    private readonly TextBox _terms = new() { Multiline = true, AcceptsReturn = true, ScrollBars = ScrollBars.Vertical, Width = 320, Height = 320 };

    public VocabularyForm(VocabularyStore store)
    {
        _store = store;
        Text = "AFKeyboard vocabulary";
        FormBorderStyle = FormBorderStyle.FixedDialog;
        MaximizeBox = MinimizeBox = false;
        StartPosition = FormStartPosition.CenterScreen;
        AutoSize = true;
        AutoSizeMode = AutoSizeMode.GrowAndShrink;
        Padding = new Padding(12);

        var saved = store.Read();
        if (saved is null) Shown += (_, _) => Warn($"Your saved list can't be read, so this shows the built-in terms. Saving replaces your list: {store.FilePath}");
        _terms.Lines = [.. saved ?? Keyterms.BuiltIn];
        _terms.Select(_terms.TextLength, 0); // ready to add to, not all selected and one keypress from gone

        var save = new Button { Text = "&Save", AutoSize = true, Anchor = AnchorStyles.Right };
        save.Click += (_, _) => SaveTerms();

        var layout = new TableLayoutPanel { ColumnCount = 1, AutoSize = true, Dock = DockStyle.Fill };
        layout.Controls.Add(new Label { Text = "&Names and words to listen for, one per line", AutoSize = true });
        layout.Controls.Add(_terms);
        layout.Controls.Add(save);
        Controls.Add(layout);
    }

    private void SaveTerms()
    {
        try
        {
            var over = _store.Save(_terms.Text);
            if (over == 0) Close();
            else Warn($"Not saved: the list is too long for the speech service. Remove about {over} characters.");
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException)
        {
            Warn($"Not saved: {e.Message}");
        }
    }

    private void Warn(string message) => MessageBox.Show(this, message, Text, MessageBoxButtons.OK, MessageBoxIcon.Warning);
}
