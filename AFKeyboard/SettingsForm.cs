using AFKeyboard.Settings;

namespace AFKeyboard;

/// <summary>Asks for the Deepgram and Groq API keys and saves them to the key store.</summary>
internal sealed class SettingsForm : Form
{
    private readonly KeyStore _store;
    private readonly TextBox _deepgram = new() { UseSystemPasswordChar = true, Width = 320 };
    private readonly TextBox _groq = new() { UseSystemPasswordChar = true, Width = 320 };

    public SettingsForm(KeyStore store)
    {
        _store = store;
        Text = "AFKeyboard settings";
        FormBorderStyle = FormBorderStyle.FixedDialog;
        MaximizeBox = MinimizeBox = false;
        StartPosition = FormStartPosition.CenterScreen;
        AutoSize = true;
        AutoSizeMode = AutoSizeMode.GrowAndShrink;
        Padding = new Padding(12);

        var keys = store.Load();
        _deepgram.Text = keys?.Deepgram ?? "";
        _groq.Text = keys?.Groq ?? "";

        var save = new Button { Text = "Save", AutoSize = true };
        save.Click += (_, _) => SaveKeys();
        AcceptButton = save;

        var layout = new TableLayoutPanel { ColumnCount = 2, AutoSize = true, Dock = DockStyle.Fill };
        layout.Controls.Add(new Label { Text = "&Deepgram API key", AutoSize = true, Anchor = AnchorStyles.Left });
        layout.Controls.Add(_deepgram);
        layout.Controls.Add(new Label { Text = "&Groq API key", AutoSize = true, Anchor = AnchorStyles.Left });
        layout.Controls.Add(_groq);
        layout.Controls.Add(new Label());
        layout.Controls.Add(save);
        Controls.Add(layout);
    }

    private void SaveKeys()
    {
        var deepgram = _deepgram.Text.Trim();
        var groq = _groq.Text.Trim();
        if (deepgram.Length == 0 || groq.Length == 0)
        {
            MessageBox.Show(this, "Paste both API keys.", Text, MessageBoxButtons.OK, MessageBoxIcon.Warning);
            return;
        }
        _store.Save(new ApiKeys(deepgram, groq));
        Close();
    }
}
