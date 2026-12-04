## What and why

<!-- What changes for an app using the SDK, and why. -->

**Ticket:** YPE-

**Swift parity:** <!-- One of: "Matches <Swift file or PR link>". "Diverges because <correctness or security | accessibility | Android convention>: <detail>". "No Swift equivalent". -->

**Design:** <!-- One of: "No visual change". "Matches <Figma node link>, deviations: <list, each with Brenden's OK>". "Not in Figma: <what was built>, pending Tim Watson". Sample-only changes: "Sample app, exempt". -->

**Tests:** <!-- List the tests or checks you ran. For behavior changes, name the tests that fail when this change is reverted. Write "No behavior change" only when the change leaves behavior unchanged. -->

## Review checklist

Must fix before merge:

- [ ] No behavior bugs: state, races, session and account, Compose recomposition, lifecycle and process death
- [ ] No public API or binary compatibility break, or one marked with a `BREAKING CHANGE:` footer
- [ ] The PR title is a conventional commit with the right release type
- [ ] Every behavior change has a test that fails without it, including each side of every fallback
- [ ] SDK UI meets accessibility minimums: 48dp targets, TalkBack roles and labels, 4.5:1 contrast
- [ ] Every KDoc and every claim in this description matches the code
- [ ] Every Greptile P1 is answered: "fixed in `<sha>` with test `<name>`" or "not changing because `<reason>`"

In the sample app, crashes, process death, and accessibility are must-fix. Everything else is a nit that can go in a follow-up ticket.
