# Which message goes where

One home per message. Never both a toast and a banner for the same thing.

| Kind | Shows as | How |
|---|---|---|
| You did something and it worked | Green toast, top, 4 s | `<Notice tone="success">` or `toast.success(...)` |
| You did something and it failed | Red toast, top, 8 s, close button | `<Notice tone="danger">` or `toast.error(...)` |
| One field is wrong | Red text under the field | field `error` prop; never a toast |
| The page could not load | Static red box with Try again | `<Notice tone="danger" inline>` or `ErrorState` |
| State you must act on | Static yellow banner, stays | `<Notice tone="warning">` |
| Help text | Static blue or grey note | `<Notice tone="info">` |

Rules in code (`app/src/design-system/components/Notice.tsx`, `toastRegistry.ts`):
- Success and danger notices go to the one shared toast stack in `ToastHost`.
- The same text is shown once. At most 3 toasts are on screen.
- Warning and info stay in the page. Add `inline` to keep a danger/success notice in the page.
