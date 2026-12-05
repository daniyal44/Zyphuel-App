#!/usr/bin/env python3
"""Convert every JPG/JPEG/PNG/BMP/TIFF/ICO under a directory to WebP.

Safety rules implemented:
  * quality configurable (default 85), method 6
  * PNG alpha/transparency preserved
  * output written next to the source with the same basename + .webp
    (or into --output-dir mirroring the relative path)
  * originals are NOT deleted or moved by default; after every output is verified
    (> 0 bytes and readable) the script reports the audit table and asks for
    confirmation before any backup move (`--move-originals`).

Usage:
    python scripts/convert_images_to_webp.py --root "D:/Games/New folder-web/Claude/images"
    python scripts/convert_images_to_webp.py --root images --quality 82
    python scripts/convert_images_to_webp.py --root images --output-dir images/webp_output

Requirements: Pillow (preferred), or the `cwebp` CLI.
The script installs Pillow automatically if neither is available.
"""

from __future__ import annotations

import argparse
import shutil
import subprocess
import sys
from pathlib import Path

QUALITY = 85
SUPPORTED = {".jpg", ".jpeg", ".png", ".bmp", ".tif", ".tiff", ".ico"}
BACKUP_DIR_NAME = "_originals_backup"


def human_mb(num_bytes: float) -> str:
    return f"{num_bytes / (1024 * 1024):.2f} MB"


def find_images(root: Path, exclude_dir: Path | None = None) -> list[Path]:
    return sorted(
        p for p in root.rglob("*")
        if p.is_file() and p.suffix.lower() in SUPPORTED
        and BACKUP_DIR_NAME not in p.parts
        and (exclude_dir is None or exclude_dir not in p.parents)
    )


def target_for(source: Path, root: Path, output_dir: Path | None) -> Path:
    if output_dir is None:
        return source.with_suffix(".webp")
    return (output_dir / source.relative_to(root)).with_suffix(".webp")


def load_pillow():
    try:
        from PIL import Image, ImageOps  # noqa: PLC0415
        return Image, ImageOps
    except Exception:
        pass

    print("Pillow not found. Installing Pillow via pip ...")
    try:
        subprocess.check_call([sys.executable, "-m", "pip", "install", "--quiet", "Pillow"])
        from PIL import Image, ImageOps  # noqa: PLC0415
        print("Pillow installed.")
        return Image, ImageOps
    except Exception as exc:
        print(f"Pillow installation failed: {exc}")
        return None


def convert_with_pillow(source: Path, target: Path, Image, ImageOps, quality: int) -> None:
    with Image.open(source) as image:
        image = ImageOps.exif_transpose(image)
        has_alpha = (
            image.mode in ("RGBA", "LA")
            or (image.mode == "P" and "transparency" in image.info)
        )
        if has_alpha:
            image = image.convert("RGBA")
        elif image.mode not in ("RGB", "L"):
            image = image.convert("RGB")

        try:
            image.save(
                target,
                format="WEBP",
                quality=quality,
                method=6,
                alpha_quality=100,
            )
        except (TypeError, ValueError):
            # Older Pillow builds may not accept alpha_quality.
            image.save(target, format="WEBP", quality=quality, method=6)


def convert_with_cwebp(source: Path, target: Path, cwebp: str, quality: int) -> None:
    command = [
        cwebp,
        "-quiet",
        "-q", str(quality),
        "-alpha_q", "100",
        "-metadata", "icc",
        "-o", str(target),
        str(source),
    ]
    subprocess.check_call(command)


def verify_output(target: Path, Image=None) -> bool:
    try:
        if target.stat().st_size <= 0:
            return False
        header = target.read_bytes()[:12]
        if header[:4] != b"RIFF" or header[8:12] != b"WEBP":
            return False
        if Image is not None:
            with Image.open(target) as image:
                image.verify()
        return True
    except Exception:
        return False


def unique_backup_path(backup_root: Path, relative: Path) -> Path:
    destination = backup_root / relative
    if not destination.exists():
        return destination
    stem, suffix = destination.stem, destination.suffix
    counter = 1
    while True:
        candidate = destination.with_name(f"{stem}__{counter}{suffix}")
        if not candidate.exists():
            return candidate
        counter += 1


def main() -> int:
    parser = argparse.ArgumentParser(description="Convert JPG/PNG images to WebP.")
    parser.add_argument(
        "--root",
        default=str(Path(__file__).resolve().parents[1] / "images"),
        help="Directory to scan recursively (default: <repo>/images)",
    )
    parser.add_argument(
        "--quality",
        type=int,
        default=QUALITY,
        help=f"WebP quality 1-100 (default: {QUALITY})",
    )
    parser.add_argument(
        "--output-dir",
        default=None,
        help="Optional separate output directory (mirrors subfolders). Default: same folder.",
    )
    parser.add_argument(
        "--keep-originals",
        action="store_true",
        help="Leave originals in place (default behaviour; kept for compatibility).",
    )
    parser.add_argument(
        "--move-originals",
        action="store_true",
        help="After all outputs verify successfully, move originals to _originals_backup.",
    )
    parser.add_argument(
        "--no-backup-move",
        action="store_true",
        help="Do not move originals to _originals_backup (default behaviour).",
    )
    parser.add_argument(
        "--delete-originals",
        "--prune-originals",
        dest="prune_originals",
        action="store_true",
        help="Delete source images that already have a verified non-empty .webp.",
    )
    parser.add_argument(
        "--missing-only",
        action="store_true",
        help="Only convert sources whose target .webp is missing or invalid.",
    )
    args = parser.parse_args()

    root = Path(args.root).expanduser().resolve()
    if not root.is_dir():
        print(f"ERROR: directory not found: {root}")
        return 2

    quality = max(1, min(100, args.quality))
    output_dir = Path(args.output_dir).expanduser().resolve() if args.output_dir else None
    if output_dir is not None:
        output_dir.mkdir(parents=True, exist_ok=True)

    images = find_images(root, exclude_dir=output_dir)
    print(f"Scanning: {root}")
    print(f"Output:   {output_dir if output_dir else 'same folder as source'}")
    print(f"Quality:  {quality} (method 6)")
    print(f"Total images found: {len(images)}")

    if not images:
        print("Nothing to convert.")
        return 0

    # Assign a unique output for every source. Same-basename duplicates such as
    # fuel.jpg + fuel.png cannot both become fuel.webp, so the later one gets a
    # suffix (fuel_png.webp) instead of being skipped.
    target_map: dict[Path, Path] = {}
    used_targets: set[Path] = set()
    for image in images:
        candidate = target_for(image, root, output_dir)
        if candidate in used_targets:
            extension = image.suffix.lstrip(".").lower()
            candidate = candidate.with_name(f"{candidate.stem}_{extension}{candidate.suffix}")
            counter = 2
            while candidate in used_targets:
                candidate = candidate.with_name(
                    f"{candidate.stem}_{counter}{candidate.suffix}"
                )
                counter += 1
        used_targets.add(candidate)
        target_map[image] = candidate

    if args.prune_originals:
        deleted = 0
        kept: list[tuple[Path, str]] = []
        for source in images:
            target = target_map[source]
            if target.exists() and verify_output(target):
                try:
                    source.unlink()
                    deleted += 1
                    print(f"[DELETED] {source.relative_to(root)} (WebP: {target.name})")
                except Exception as exc:
                    kept.append((source, f"delete failed: {exc}"))
            else:
                kept.append((source, f"no verified WebP at {target.name}"))
        print()
        print("=" * 62)
        print("              ORIGINAL PRUNE SUMMARY")
        print("=" * 62)
        print(f"  Sources scanned         : {len(images)}")
        print(f"  Originals deleted       : {deleted}")
        print(f"  Kept (missing WebP)     : {len(kept)}")
        print("=" * 62)
        for path, reason in kept:
            print(f"  KEPT {path}: {reason}")
        return 0 if not kept else 1

    pillow = load_pillow()
    cwebp = None if pillow else shutil.which("cwebp")
    if pillow is None and cwebp is None:
        print("ERROR: no converter available. Install Pillow (`pip install Pillow`) or cwebp.")
        return 3

    converted: list[tuple[Path, Path, int]] = []
    failed: list[tuple[Path, str]] = []
    skipped: list[tuple[Path, str]] = []

    for source in images:
        target = target_map[source]

        if args.missing_only and target.exists() and verify_output(
            target, pillow[0] if pillow else None
        ):
            skipped.append((source, f"already converted: {target.name}"))
            continue

        original_size = source.stat().st_size
        try:
            target.parent.mkdir(parents=True, exist_ok=True)
            if target.exists():
                target.unlink()
            if pillow is not None:
                convert_with_pillow(source, target, pillow[0], pillow[1], quality)
            else:
                convert_with_cwebp(source, target, cwebp, quality)
            if not verify_output(target, pillow[0] if pillow else None):
                failed.append((source, "output missing, empty, or unreadable"))
                if target.exists():
                    target.unlink()
                continue
            converted.append((source, target, original_size))
        except Exception as exc:
            failed.append((source, str(exc)))
            if target.exists():
                target.unlink()

    # Originals stay untouched unless the caller explicitly opts in after the audit.
    moved = 0
    if converted and not failed and output_dir is None and args.move_originals and not (
        args.keep_originals or args.no_backup_move
    ):
        backup_root = root / BACKUP_DIR_NAME
        for source, _target, _size in converted:
            relative = source.relative_to(root)
            destination = unique_backup_path(backup_root, relative)
            destination.parent.mkdir(parents=True, exist_ok=True)
            try:
                shutil.move(str(source), str(destination))
                moved += 1
            except Exception as exc:
                failed.append((source, f"converted but backup move failed: {exc}"))

    original_total = sum(size for _s, _t, size in converted)
    webp_total = sum(target.stat().st_size for _s, target, _size in converted)
    saved = original_total - webp_total
    saved_pct = (saved / original_total * 100.0) if original_total else 0.0

    print()
    print("=" * 62)
    print("                 WEBP CONVERSION SUMMARY")
    print("=" * 62)
    print(f"  Total images found      : {len(images)}")
    print(f"  Successfully converted  : {len(converted)}")
    print(f"  Skipped                 : {len(skipped)}")
    print(f"  Failed                  : {len(failed)}")
    print(f"  Originals moved to      : {BACKUP_DIR_NAME} ({moved})" if moved else
          "  Originals               : left in place")
    print("-" * 62)
    print(f"  Original total size     : {human_mb(original_total)}")
    print(f"  New WebP total size     : {human_mb(webp_total)}")
    print(f"  Space saved             : {human_mb(saved)} ({saved_pct:.2f}%)")
    print("=" * 62)
    print()
    if not moved:
        print("Originals are untouched. No files were deleted and no code references were changed.")
        print("Review the .webp files, then confirm before moving/deleting originals.")
        print("Optional backup move after confirmation: --move-originals")

    if skipped:
        print("\nSkipped:")
        for path, reason in skipped:
            print(f"  - {path}: {reason}")
    if failed:
        print("\nFailed:")
        for path, reason in failed:
            print(f"  - {path}: {reason}")
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
