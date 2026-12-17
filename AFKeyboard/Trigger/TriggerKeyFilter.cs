namespace AFKeyboard.Trigger;

public readonly record struct KeyDecision(bool Swallow, TriggerEvent? Event);

/// <summary>
/// Pure key-routing rules for the low-level keyboard hook: decides whether to swallow a key event
/// and which <see cref="TriggerEvent"/> to emit for the chosen Trigger key (and Esc while active).
/// </summary>
public sealed class TriggerKeyFilter
{
    private const uint VK_ESCAPE = 0x1B;

    private uint _triggerVk;
    private uint _downVk;
    private uint _staleDownVk;
    private bool _escDown;

    public TriggerKeyFilter(TriggerKey key)
    {
        _triggerVk = key.VirtualKeyCode();
    }

    public void SetTriggerKey(TriggerKey key) => Volatile.Write(ref _triggerVk, key.VirtualKeyCode());

    public KeyDecision Process(uint vkCode, bool isDown, bool isUp, bool isInjected, bool swallowEsc)
    {
        if (isInjected)
            return new KeyDecision(Swallow: false, null);

        if (vkCode == VK_ESCAPE)
        {
            if (isDown && swallowEsc && !_escDown)
            {
                _escDown = true;
                return new KeyDecision(Swallow: true, TriggerEvent.Esc);
            }
            if (_escDown)
            {
                if (!isDown) _escDown = false;
                return new KeyDecision(Swallow: true, null);
            }
            return new KeyDecision(Swallow: false, null);
        }

        var activeVk = Volatile.Read(ref _triggerVk);
        if (vkCode != activeVk)
        {
            if (vkCode == _downVk)
            {
                if (isUp) _downVk = 0;
                return new KeyDecision(Swallow: true, null);
            }
            if (vkCode == _staleDownVk)
            {
                if (isUp) _staleDownVk = 0;
                return new KeyDecision(Swallow: true, null);
            }
            return new KeyDecision(Swallow: false, null);
        }

        if (isDown)
        {
            if (_downVk == activeVk)
                return new KeyDecision(Swallow: true, null);
            if (_downVk != 0)
                _staleDownVk = _downVk;
            _downVk = activeVk;
            return new KeyDecision(Swallow: true, TriggerEvent.KeyDown);
        }
        if (isUp && _downVk == activeVk)
        {
            _downVk = 0;
            return new KeyDecision(Swallow: true, TriggerEvent.KeyUp);
        }
        return new KeyDecision(Swallow: true, null);
    }
}
