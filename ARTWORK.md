# Android prototype artwork

Created with the built-in ChatGPT Images generator. The production files are in `app/src/main/res/drawable-nodpi/`.

| Resource | Contents |
| --- | --- |
| `house_day.webp` | Sunny residential exterior, PV array, inverter, battery and grid pole |
| `tool_multimeter.webp`, `tool_thermal.webp`, `tool_clamp.webp`, `tool_diagram.webp`, `tool_log.webp` | Tool sprites sliced from the generated transparent sheet |
| `launcher_art.webp` | Launcher and app emblem |

Normalized coordinates in the cropped scene image are PV (0.25, 0.19), inverter (0.64, 0.68), battery (0.64, 0.87) and grid (0.94, 0.24). Use the same image-to-view transform for the image and hotspots.

## Generation prompts

### House

Use case: stylized-concept. Produce the clean portrait scene background for a native mobile solar-and-battery fault detective game. Wide view of a warm white modern two story suburban home, blue photovoltaic array prominent on its charcoal angled roof in upper left, a compact rectangular white wall-mounted inverter visibly centered around 55% width and 49% height, taller white floor-standing home battery below it at 57% width 75% height inside the open garage, distant power pole at right edge. Beautiful polished game environment art, realistic 3D rendered architectural green landscaping, sunny cyan sky, warm daylight. Compose to be readable even as a small landscape crop of the central area, keep all equipment visible. Device surfaces simple. Render only the scene artwork, no UI no words no overlays no labels no diagrams no arrows no status lights or warning icons. Portrait 4:5 or 3:4.

### Tool sheet

Use case: stylized-concept. Create a game inventory sprite sheet of exactly five isolated premium realistic 3D instrument icons, placed left to right in five equally wide columns in one horizontal row on a genuine transparent alpha background: yellow digital multimeter, compact handheld thermal camera with colorful thermal display, red-jaw clamp meter, small tilted tablet showing abstract blue wiring diagram, compact black event-log terminal with abstract cyan lines. Each centered uniformly in its own fifth with equal padding. Matching scale and perspective, punchy shapes that read at 40 dp. Wide landscape 3:1 composition. Keep silhouettes and any shadows entirely inside their allotted fifth. No labels, text, badges, backgrounds, shelves, UI frames, or overlapping silhouettes.

### Launcher

Use case: logo-brand. Android launcher artwork, centered square app icon for Solar & Battery Fault Detective. Bold simple premium game emblem: a golden sun partially behind a deep blue photovoltaic panel, with a cyan magnifying glass in front of one corner. Rich plain deep navy background fills the entire square, with very subtle cyan glow around the emblem. Crisp readable silhouette at 48 pixels, keep all important objects within center 64 percent to survive adaptive masking. Original icon art only, no words, text, borders, device frames, or extra symbols.

## Mission cutaway redesign

`app/src/main/res/drawable-nodpi/house_cutaway.webp` is the new illustrated mission environment, generated with the built-in ChatGPT Images tool and cropped to 1448 × 970. The case JSON holds the normalized hotspots. The older scene and all five original tool sprites are retained.

### Generation prompt

Use case: stylized-concept. A single environment asset for a polished native mobile educational energy-detective video game. Landscape 4:3 or 3:2. Art only. Three-quarter front perspective, a modern white-and-slate two-story solar home shown as a game-ready architectural dollhouse cutaway with an open garage on the right and a warm readable living room on the left, with a crisp roof carrying a large brilliant blue photovoltaic array in the upper-left half. Inside the open right garage show a visibly distinct small light gray wall-mounted rectangular inverter centered roughly at (64% width, 58% height), taller white battery cabinet below it at approx (64%, 80%); grid power pole at (91%, 30%). Keep room between the inverter and battery so each can be selected. Roof panels at (30%, 30%). The digital artwork should feel crafted, rich detail in materials yet with clean silhouettes, a high-end stylized 3D rendering with warm amber interior lights and crisp cool blue daylight with saturated green landscaping. Keep the front, roof, both devices, and grid pole within the image with small outer margins, composed for small phone viewing. Original new house design. No UI, lettering, status symbols, people, numbers, badges, overlays, luminous arrows or schematic lines. Clearly separated focal objects, no unnecessary clutter.

## Callout and field-tool artwork

Original art created with the built-in ChatGPT Images tool. The transparent sheet was sliced into four Android WebP assets in `app/src/main/res/drawable-nodpi/`.

- `ui_callout_guided.webp` — field-training clipboard.
- `ui_callout_practice.webp` — magnifier and solar panel.
- `ui_toolbox.webp` — technician’s tool case.
- `ui_notebook.webp` — field notebook.

### Generation prompt

Use case: stylized-concept. One production-ready transparent inventory sprite sheet for a professional solar service training mobile app. Create four isolated original icons in a single perfectly spaced horizontal row, each centered in its own equal-width quarter, no overlaps and 12% safety padding. Left to right: (1) an amber-edged silver field-training clipboard with a dark blue solar-grid diagram and a yellow check, (2) an inspection magnifying glass with dark navy and brushed metallic handle magnifying a tiny angled cobalt solar panel, (3) a sturdy charcoal technician toolbox with warm gold corner bumpers and one recessed blue handle, (4) a rugged ink-blue field notebook with visible white page edges and a simple small golden lightning tab. Premium realistic 3D hard-surface product rendering, clean strong silhouettes visible at 32–48 dp, three-quarter angle, dark navy, brushed steel and restrained warm golden sun accents. Even neutral studio key light. No label text, letters, numerals, frames, tiles, borders, background, people, stickers, large outer shadows or ground plane. Genuine transparent alpha. Wide 4:1 if possible, all icons the same optical size. Each object entirely contained in its allotted quarter.

## Field-equipment launcher and Home logo

The built-in ChatGPT Images tool created the previous square field-equipment emblem. `app/src/main/res/drawable-nodpi/launcher_field.webp` (512 × 512) is retained as a fallback.

### Generation prompt

Use case: logo-brand. Generate a new original square Android launcher logo for Solar & Battery Fault Detective, a professional solar-service diagnosis training app. Match premium realistic hard-surface illustrated field equipment: graphite, ink-blue leather, brushed steel, and deep amber molded protective bumpers. Emblem: a chunky angled deep cobalt photovoltaic panel, partially covered by a large brushed steel inspection magnifier with navy handle and restrained amber collar. A simple matte amber sun disc with three bold short rays behind the panel. Crisp bold compact silhouettes readable as a 40px app icon, realistic material shading and highlights with sober industrial tool branding. Put emblem within central 67% of the square to survive circle masks. Full-bleed charcoal navy subtly textured background, quiet contrast near edges, no border. Do not include text, letters, numerals, neon, cyan, green, exaggerated cartoon gloss, or extra objects. Square composition.

## Home best-score medallion

The built-in ChatGPT Images tool created the original gold-and-steel medallion. Production resource: `app/src/main/res/drawable-nodpi/ui_best_score.webp` (192 × 192, transparent).

### Generation prompt

Use case: logo-brand. Create one original transparent cutout icon for the Best score indicator in a professional solar service training app. A compact rugged hexagonal achievement medallion, dark graphite navy center plate, broad embossed golden star as the single focal mark, warm brushed equipment-gold bevel and a slim brushed-steel edge. Straight on with a hint of depth, realistic materials matching photographed or realistic 3D handheld inspection gear, clearly readable at 24dp on navy, disciplined silhouette and no fine clutter. Centered square with quiet padding. No text, digits, XP, ribbons, background tile, neon, sparkles, separate pieces or decorative rays. Genuine alpha around the object.

## Solar launcher and splash emblem

The built-in ChatGPT Images tool generated `launch_emblem.webp` for the branded splash and Home. The same artwork is padded for the adaptive icon in `launch_icon_foreground.webp` and flattened onto navy for the launcher fallback.

### Generation prompt

Create an original, text-free square emblem for Solar & Battery Fault Detective, using the PLC Fault Detective launcher as a palette and industrial-rendering reference. A vivid solar-gold hard hat sits on a graphite home battery with three status lamps. An angled cobalt photovoltaic panel with a silver frame sits in front, beside a brushed steel inspection magnifier with navy glass and a gold lightning bolt. Use a compact silhouette, decisive contrast, warm yellow-gold and controlled blue reflections. Keep every object within a square genuinely transparent canvas. Omit lettering, borders and background.

## Splash wordmark

The built-in ChatGPT Images tool generated the transparent lettering in `app/src/main/res/drawable-nodpi/launch_wordmark.webp`. The splash pairs it with the separate solar emblem and exposes the full app name to accessibility services.

### Generation prompt

Create an original deluxe game-title WORDMARK ASSET ONLY for Solar & Battery Fault Detective. Use the supplied reference only for the professional industrial mystery game tone and the yellow-gold / silvery-white branding. Draw exactly these three centered lines of lettering (case and spelling are important): top line 'SOLAR & BATTERY', middle line 'FAULT', bottom line 'DETECTIVE'. No other text anywhere. Design distinctive custom display lettering rather than generic typed text: carefully spaced compact heavy engineered letterforms, upright with subtly clipped machined corners, recognizable and very clear letter shapes, strong silhouettes, clean counters, and restrained dimensional precision inspired by stamped industrial equipment nameplates. Middle FAULT is warm brushed solar gold with a restrained pale-gold key edge and shallow dark navy bevel. Bottom DETECTIVE is cool ivory-steel with a slim blue-steel lower bevel and very bright faces. Balance these main lines to make one close-knit visual block, with FAULT a little taller and DETECTIVE longer and slightly shallower, tight interline spacing but no overlaps. Top SOLAR & BATTERY is small but clear, steel-white with a warm hint, widely tracked, with a tiny thin warm-gold tapered rule on either side as part of the lettering lockup. Visually weighted for a 320 px wide mobile splash wordmark under an existing illustrated gold hard hat and solar panel mark. High-end graphic identity, clearly readable when reduced, no rough grunge, no bright cyan, no lens flares, no shadows floating beyond the text. No plaque, rectangle, colored band, boxed word, badge, background, icons, hard hat, equipment, or illustration. True transparent RGBA background. Wide horizontal wordmark composition, tightly framed but keep clear margins. Typography is the only subject.

## Home dashboard artwork

Home reuses the solar emblem, house cutaway, and five mission tools. The casebook, chapter crests, case thumbnails and Home utility artwork come from the project’s `future-assets` pack. Their source images and prompts are recorded in that pack’s `asset-manifest.json` and `generation-prompts.txt`. Bundled copies are named `home_*.webp` in `app/src/main/res/drawable-nodpi/`.

## Unexpected House Load scene (C09)

`scene_house_load.webp` (1536 × 1024) is original ChatGPT Images art: a closed-equipment utility-room cutaway with a separate dryer, wall-mounted household monitor and battery, framed to read on a phone, with a built-in image tool and no text. Marker anchors (full source coordinates): dryer (0.23, 0.59), household monitor (0.54, 0.40), battery (0.80, 0.56), optional PV view through the window (0.73, 0.145). C07 and C08 reuse `scene_utility_bay.webp` with its existing anchors. Scenes at least 1.8:1 wide (the utility bay) are drawn whole (Fit) with markers on the identical transform.

## Utility bay and grid outlook scenes

`scene_utility_bay.webp` (1774x887) and `scene_grid_outlook.webp` (1536x1024) are original images generated with ChatGPT Images and staged with the future-assets pack. They are used by C04–C06. Marker anchors are normalised: utility bay inverter (0.25, 0.45), battery (0.47, 0.58), gateway (0.645, 0.48), meter (0.80, 0.48); grid outlook PV (0.28, 0.24), inverter (0.47, 0.64), grid pole (0.875, 0.25).

## Accuracy scene edits (C02, C06, C10, C12)

Three scenes were edited with Codex image generation from the existing originals. Framing and object positions are kept, so the marker anchors are unchanged.

- `scene_grid_outlook.webp` (1536x1024, C06) was redrawn as a grid outage on a sunny afternoon. Interior lights are off and the inverter display is blank apart from standby. This matches anti-islanding with no backup circuit. Prompt: "Same image, same framing. Sunny afternoon during a grid outage: all interior lights off, the inverter display dark apart from a standby light, no warning light, power lines intact."
- `scene_house_partial_shade.webp` (1532x1026, C02, C12) was redrawn so a tree to the south shades most of the array, leaving the upper-right panels in sun. Prompt: "Same image, same framing. A large tree's shadow covers most of the solar array; only the upper-right panels stay in full sun."
- `scene_house_chimney_shade.webp` (1532x1026, C10) is new. It starts from the house scene and adds one clear chimney shadow on the panel beside the chimney, with its centre at about (0.264, 0.294). Prompt: "Same image, same framing and pixel positions. Add one clearly visible midday shadow cast by the chimney onto the adjacent solar panel; nothing else changes."

- `scene_house_chimney_clear.webp` (1532x1026, C10 shade bench) and `scene_house_shade_clear.webp` (1532x1026, C12 trial bench) are shadow-free copies of the two shade scenes, edited with Codex. Framing and pixel positions are unchanged; the bench draws the shadow natively from the selected sample, so the art no longer shows shade at clear times or after the trial clears it (each case's `afterScene`, which `ShadeScene` draws on). They are also the verification scene once the shadow-free window is shown: C10 uses the chimney copy, C02 and C12 the shade copy. The drawn band falls away from the sun, and in C12 it leaves the upper-east quarter of the array in sun, as the inspection reports. Prompt: "Same image, same framing, same size and pixel positions. Remove all shadow from the solar panels so every panel is in even full sun; keep the chimney (or tree) and everything else."

- `home_case_06.webp` (362x362, C06 casebook thumbnail) was redrawn with Codex from the old dusk thumbnail. It now shows a sunny afternoon with every interior and wall light off, to match the outage. Prompt: "Same composition and style. Bright clear sunny afternoon, panels in sun; grid outage with every interior light and the wall lamp off; power lines intact; no people, text or warning symbols."

## Bench equipment photographs (C07, C08)

`bench_cold_battery.webp` and `bench_charge_recorder.webp` (both 1536 × 1024, 3:2) are original photoreal images used as the equipment picture in the C07 morning log and C08 charge recorder benches. On narrow widths the app shows a landscape banner crop (C07 1.75:1 starting 1% down, which keeps the upper cabinet, cold daylight and handheld monitor; C08 2.4:1 starting 22% down, which keeps the whole recorder). From 560 dp wide, and at normal text size, the whole picture sits beside the readings. Nothing is drawn over either photo: the screens in them are not used for data, and every reading is native text next to or below the picture.

## Grid and evening benches (C06, C13)

C06 uses original ChatGPT Images artwork in `bench_grid_meter.webp` (1536 × 1024). The sealed meter is shown in a wide crop on phones and in full beside the controls on wider layouts. Its data comes from native readouts. C13 reuses `scene_house_blue_hour.webp` above the evening load chart.

## Final service benches (C14, C15)

The original ChatGPT Images assets `bench_service_record.webp` and `bench_bms_analyzer.webp` are 1536 × 1024. C14 uses the workbench photo as a banner above the chronology board. C15 uses the analyzer photo beside or above the native selector and readouts.

## Diagnosis choice icons

`diag_night`, `diag_cloud`, `diag_shade`, `diag_cold`, `diag_battery_hold`, `diag_battery_full`, `diag_data_feed`, `diag_house_load` (256 × 256 WebP, off-white tile) were sliced from one 4×2 sheet generated with ChatGPT Images via Codex CLI. They are mapped to hypothesis ids by keyword in `MissionSheets.kt` (`hypothesisArt`); other choices reuse the `kit_*` art.

### Generation prompt

Use case: stylized-concept. One production-ready inventory sprite sheet for a professional solar service training mobile game. Exactly eight isolated original icons in a 4 columns x 2 rows grid: night sky with moon over a cobalt panel; cloud partly covering the sun above a panel; tree branch shading half a panel; frosty battery cabinet with snowflake; battery cabinet with a steel padlock; battery cabinet with full green level bar; energy meter with broken signal and clock; house cutaway with kettle and washing machine glowing amber. Premium realistic 3D hard-surface rendering, brushed steel, white enamel, deep cobalt and restrained amber accents, readable at 40dp. Plain flat off-white #FAF6EA background. No text, numerals, labels, frames, people or ground shadows. Landscape 2:1.

## Real-world field photographs (debrief)

Thirteen original photoreal images (`field_*.webp`, 1080 × 720, 3:2) were generated with ChatGPT Images via Codex CLI, one generation per file, and downscaled from 1536 × 1024. Each case's `realWorld.art` in its JSON names one of them, and the debrief's "In the real world" card shows it as a 2.2:1 centre crop above the note. Nothing is drawn over the photos.

| Resource | Subject | Cases |
| --- | --- | --- |
| `field_night` | House and array at night, windows lit | C01, C13 |
| `field_tree_shade` | Tree shadow over most of an array | C02, C12 |
| `field_chimney_shade` | Chimney beside a row of panels | C10 |
| `field_battery_isolator` | Rotary isolator beside a battery cabinet | C03, C14 |
| `field_bms_hold` | Battery cabinet with an amber status strip and data cable | C03B, C15 |
| `field_gateway` | Monitoring gateway, router and a blank phone | C04, C17 |
| `field_inverter_setup` | Gloved hands with a tablet at an inverter | C05 |
| `field_outage` | Utility bucket truck at a street pole | C06 |
| `field_cold_battery` | Battery cabinet in a frosty garage | C07 |
| `field_battery_full` | Battery cabinet with a full level bar | C08 |
| `field_house_load` | Tumble dryer and oven running | C09 |
| `field_ct_clamp` | Split-core current sensor with its direction arrow | C11, C18 |
| `field_clipping` | Large array above one compact inverter | C16 |
| `field_input_open` | Inverter underside with one pair of DC connectors pulled apart | C19 |
| `field_voltage_rise` | Street pole transformer above rooftop arrays | C20 |
| `field_damp_start` | Dew-covered panel edge with a cable connector on the rail | C21 |

### Shared prompt style

Realistic documentary field-service photograph, natural light, clean modern residential equipment with plain unbranded white and brushed-steel housings, shallow depth of field, single clear subject centred, readable as a small phone thumbnail. No text, letters, numerals, logos, labels or overlays; no faces; no exposed conductors, open terminals or sparks; equipment covers closed. Landscape 3:2.

## Casebook thumbnails (C19, C20, C21)

`home_case_19.webp`, `home_case_20.webp` and `home_case_21.webp` (1200x800) and the three debrief photos above were generated with Codex from `.scratch/art_new_cases.txt`, in the casebook's photoreal house style: C19 a clear-day house with a sixteen-panel array and a wall inverter with its DC cables below; C20 a sunny street with rooftop arrays and a pole transformer; C21 a misty sunrise with dew on the array and the wall inverter. No text, logos or people doing electrical work.
