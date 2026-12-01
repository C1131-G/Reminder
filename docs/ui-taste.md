# My mobile UI taste

The rules I've learned from building Crou with you. Hand this file to any designer, agent or new project so the app keeps feeling the same.

## 1. The overall feel

- **A 2026 iOS app, on Android.** It should look and feel like a polished Apple app. Material 3 is only the plumbing underneath it.
- **Calm and grouped.** Lists are inset rounded groups on a soft grey background, like iOS Settings, not edge-to-edge cards or heavy Material surfaces.
- **One accent colour.** Indigo carries every action. Green, red and orange appear only to mean done, not done/delete, and warning.
- **Quiet by default.** No decorative gradients, no busy illustrations and no extra badges. Every element has to earn its place.

## 2. Colour

| Token | Light | Dark |
| --- | --- | --- |
| Accent (indigo) | `#5856D6` | `#7D7AFF` |
| Grouped background | `#F2F2F7` | black |
| Cell | white | `#1C1C1E` |
| Fill (pressed and controls) | `#E9E9EE` | `#2C2C2E` |
| Separator | `#C6C6C8` | `#38383A` |
| Secondary label | `#6E6E73` | `#98989F` |
| Tertiary label | `#AEAEB2` | `#636366` |
| Green (done) | `#248A3D` | `#30D158` |
| Red (not done, delete) | `#D70015` | `#FF453A` |
| Orange (warning) | `#C93400` | `#FF9F0A` |

- Light and dark are both first-class and follow the system.
- Secondary text is grey, never a second accent colour.

## 3. Type (SF-style scale, tight tracking)

| Role | Size / line | Weight | Tracking |
| --- | --- | --- | --- |
| Large title | 34 / 41 | Bold | −0.6 |
| Title 2 | 28 / 34 | Bold | −0.4 |
| Title 3 | 22 / 28 | Bold | −0.3 |
| Headline | 17 / 22 | SemiBold | −0.2 |
| Body | 17 / 22 | Regular | −0.2 |
| Subhead | 15 / 20 | Regular | −0.1 |
| Footnote | 13 / 18 | Regular | 0 |
| Caption | 12 / 16 | Medium | +0.1 |

- Big text gets negative tracking and small text gets none or slightly positive.
- Hierarchy comes from weight and size together, not colour.
- Every screen opens with a large bold title.

## 4. Layout and shape

- Screen gutter is **20 dp**.
- Inset groups use a **22 dp** corner radius. Controls use **14 dp**, and pills and segmented controls are fully round.
- Section headers sit above a group: 24 dp above, 8 dp below, 16 dp side inset.
- Section footers explain the group in one short, plain sentence.
- Rows are at least **48 dp** tall, with 16 dp horizontal and 11 dp vertical padding.
- Dividers are **0.5 dp hairlines** inset 16 dp from the left. Never use full-width or thick lines.
- Every tap target is **48 dp** or larger, including the completion circle, each segment and each pill.

## 5. Components I use

- **InsetGroup + CellRow + CellDivider** for every list.
- **SectionHeader and SectionFooter** around groups.
- **ActionCell** for a single action inside a group, such as "Check again" or "Download and install".
- **CompletionCircle**: a 24 dp ring that fills with a springy check, on a 48 dp target.
- **SegmentedControl**: iOS-style, with a white sliding thumb with a soft shadow.
- **ChoicePill** for quick picks, such as 2, 3, 7, 10, 14, 15 or 30 days.
- **OptionCard + Reveal**: pick a card, and its extra settings slide open underneath it.
- **PrimaryButton** (52 dp, filled) for the one main action. **TintedButton** (44 dp) for secondary ones.
- **Bottom sheets** for creating and editing, not full new screens.
- **Icon buttons in the top bar** for modes, such as + to add and ⇅ to reorder, which turns into ✓ when finished.

## 6. Motion and feedback

- **Critically damped springs everywhere**, with no bounce and medium-low stiffness. They should be smooth, never wobbly.
- **Press feedback starts on touch-down.** The row fill appears instantly, and buttons scale to **0.97** and spring back.
- A small bounce (damping about 0.7) is only allowed on the check mark popping in, because ticking is a moment of achievement.
- Everything can be interrupted. Animations start from where things currently are.
- Respect reduced motion.

## 7. How things behave (interaction rules)

- **Everything can be undone.** Done can be undone, not done can be undone, and tapping the same control again reverts it.
- **Each item gets its own done and not-done.** Steps work exactly like tasks: a tick for done, a cross for not done, and tapping either again undoes it. There are no blanket "mark all" buttons.
- **The parent follows its children.** A task counts as done only when all its steps are done. Undoing one step reopens the task.
- **Drag to reorder** tasks, steps and habits. A reorder mode shows grip handles, and the order is saved.
- **Edit in place.** Tap a step's words to edit them, rather than opening another screen.
- **Show counts, not stats clutter.** Show "3/5 steps" and drop extra details like how many times something was done.
- **Flexible schedules.** Habits can run on weekdays or every N days (2–365), such as a haircut every 15 days. Show the status in plain words: "Due today", "Due within 4 days", or "Done · next round in 9d".

## 8. Words

- Short, human and plain, written in the second person: "Tap a step's words to edit it."
- Labels use sentence case and no jargon. Say "Every 15 days", not "Interval: 15".
- Errors say what to do next: "Couldn't reach GitHub. Check your connection."
- Footers explain how a section works in one sentence.

## 9. Data and trust

- **Cloud first, offline always works.** While online, always use and pull from the cloud. While offline, save on the phone and sync on its own later. Deletes sync across devices.
- **Updates live in Settings.** The app checks GitHub when Settings opens and installs in two taps.
- The app never loses the user's work silently. Conflicts are shown so the user can resolve them.

## 10. Shipping habits

- Version bump on every build, named `Crou-<version>-<sha>.apk` on the Desktop, with older APKs moved to the Recycle Bin.
- Commit and push to main with **no AI or co-author names** in the message.
- Apply database migrations before shipping a build that needs them.
