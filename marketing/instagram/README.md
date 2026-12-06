# Instagram content

Posts and reels for the Challengor Instagram account. The stories are told through the demo user Charlotte and
her friend Chico (`composeApp/.../data/DemoData.kt`); the app is never written as a person.

| File | What |
|---|---|
| `captions.md` | Caption, hashtags, alt text, audio tip and pinned comment for every post and reel |
| `plan.md` | 3-week posting plan (from Mon 7 Dec 2026), grid order, story ideas |
| `profile.md` | Bio, highlights, more ideas |
| `posts/NN-name/index.html` | One post; each `<section class="slide">` is one carousel picture (1080x1350) |
| `reels/NN-name/scene.html` | Motion reel, drawn frame by frame (`window.DURATION`, `window.setTime(t)`) |
| `reels/{01,03,09}-*/record.js` | Screen recordings of the landing page (09: plain scroll, no captions) and the web app demo |
| `shared/` | `brand.css`, `pin.js` (callouts on screenshots), `motion.js` (easing for reels) |
| `out/` | Finished PNG and MP4 files (git-ignored) |

## Render

Needs Chrome or Edge. ffmpeg comes from npm.

```sh
cd marketing/instagram
npm install
npm run posts            # out/posts/<name>/01.png ...
npm run reels            # out/reels/02, 04, 05 (.mp4 + -cover.png)
npm run record           # out/reels/01, 03, 09 (a few min each)
npm run posts -- 03      # only names that contain "03"
```

Reel 03 films the web demo; the advent task it taps depends on today's date, so a re-run on another day may need
new tap positions in `reels/03-start-a-challenge/record.js`.
