@echo off
REM Convert all JPG/JPEG/PNG images under .\images to WebP (quality 85, method 6).
REM Originals are kept by default. After reviewing the audit, rerun with
REM   convert_images_to_webp.bat --move-originals
REM to move originals into images\_originals_backup.

cd /d "%~dp0"
python scripts\convert_images_to_webp.py --root "%~dp0images" %*
pause
