from pathlib import Path
import re

root = Path(r'e:\CODE\JAVA\VR-Panorama')
files = [p for p in root.rglob('*.html') if 'target' not in p.parts and '.git' not in p.parts]
nav_pattern = re.compile(r'<nav\b[^>]*>.*?</nav>', re.IGNORECASE | re.DOTALL)
href_pattern = re.compile(r'(?P<prefix>href\s*=\s*["\'])(?P<path>[^"\']+?)(?P<suffix>\.html)(?P<tail>(?:[?#][^"\']*)?)(?P<quote>["\'])')


def read_text(path: Path):
    for enc in ('utf-8', 'utf-8-sig', 'gb18030', 'gbk', 'cp1252', 'latin-1'):
        try:
            return path.read_text(encoding=enc), enc
        except UnicodeDecodeError:
            continue
    return path.read_text(encoding='utf-8', errors='ignore'), 'utf-8'


changed = []
for path in files:
    text, enc = read_text(path)
    def repl_nav(match):
        return href_pattern.sub(lambda m: m.group('prefix') + m.group('path') + m.group('tail') + m.group('quote'), match.group(0))
    new_text = nav_pattern.sub(repl_nav, text)
    if new_text != text:
        path.write_text(new_text, encoding=enc)
        changed.append(str(path.relative_to(root)))
print(f'processed_files={len(changed)}')
for item in changed[:200]:
    print(item)
