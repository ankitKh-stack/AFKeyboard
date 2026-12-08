# How do we test Dictation on Windows?

Type: grilling
Status: open
Blocked by: 11

## Question

Which parts of the Windows v1 get automated tests and which stay manual? Consider the `Pipeline/` seam (recorded audio fixtures against real or faked providers), the Trigger timing rules from ticket 08 (taps under 300 ms, double-tap, Esc), the failure cases from ticket 11, and Insertion into real apps (likely manual: which apps make the checklist?). Is there a small set of recorded Dictations that every change is checked against?
