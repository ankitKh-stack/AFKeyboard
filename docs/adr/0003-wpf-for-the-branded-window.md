# WPF for the branded window, WinForms for the tray

The main window and first-run setup get AFKeyboard's own brand, not the standard Windows look, so we build them in WPF, where every control can be restyled. The tray icon stays in WinForms, because WPF has none built in, and both run in the same app. WinForms alone was rejected because custom styling means hand-drawing controls; WinUI 3 because its strength is looking native, which we don't want, and it is harder to combine with the existing app.
