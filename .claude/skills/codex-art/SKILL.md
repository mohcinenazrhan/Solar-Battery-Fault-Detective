---
name: codex-art
description: Generate new or replacement raster art (scene, bench photo, field_* debrief photo, thumbnail) with Codex and wire it into the app. Use whenever a case or screen needs an image; never draw substitute raster art yourself.
---

# Codex art

1. Check `ARTWORK.md` and `app/src/main/res/drawable-nodpi/` for an existing image that fits; shared art is fine.
2. Write the prompt to a scratch file. House style: photoreal residential scene, daylight unless the case needs otherwise, no brand names or logos, no readable screens with real UI, no people doing electrical work, nothing that reads as a procedure. State size and framing (debrief photos `field_*`: 1080x720 landscape; scenes keep their existing framing and pixel positions when editing).
3. Run Codex with image generation, writing into a scratch folder:
   `codex exec -s workspace-write --skip-git-repo-check -o <out.md> - < <prompt.txt>`
   (run it from the android folder; add `run_in_background` for long jobs and wait on `<out.md>`).
4. View every result before use. Regenerate if the key detail is missing (for example a shadow that must be visible).
5. Convert to WebP at the target size (Pillow), save as `drawable-nodpi/<name>.webp`, lowercase snake_case.
6. Record it in `ARTWORK.md`: name, size, case(s), prompt, and any marker/anchor coordinates the code uses.
7. If markers or overlays are drawn over it, align them on the device (see `device-check`).
