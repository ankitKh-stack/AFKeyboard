namespace AFKeyboard.Tests;

public sealed class SingleInstanceTests
{
    [Fact]
    public void First_copy_owns_the_instance_and_a_second_copy_signals_it_to_show()
    {
        var name = $"AFKeyboard.Test.{Guid.NewGuid():N}";
        using var signaled = new ManualResetEventSlim();

        using var first = SingleInstance.TryAcquire(name, () => signaled.Set());
        Assert.NotNull(first);

        using var second = SingleInstance.TryAcquire(name, () => { });
        Assert.Null(second);
        Assert.True(signaled.Wait(TimeSpan.FromSeconds(2)));
    }

    [Fact]
    public void Second_copy_can_skip_signaling_the_first_copy()
    {
        var name = $"AFKeyboard.Test.{Guid.NewGuid():N}";
        using var signaled = new ManualResetEventSlim();

        using var first = SingleInstance.TryAcquire(name, () => signaled.Set());
        Assert.NotNull(first);

        using var second = SingleInstance.TryAcquire(name, () => { }, signalExisting: false);
        Assert.Null(second);
        Assert.False(signaled.Wait(TimeSpan.FromMilliseconds(150)));
    }

    [Fact]
    public void Disposing_the_first_copy_allows_a_later_copy_to_acquire()
    {
        var name = $"AFKeyboard.Test.{Guid.NewGuid():N}";
        using (var first = SingleInstance.TryAcquire(name, () => { }))
            Assert.NotNull(first);

        using var next = SingleInstance.TryAcquire(name, () => { });
        Assert.NotNull(next);
    }
}
