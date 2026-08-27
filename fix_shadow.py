import os, re

files_to_process = []
files_to_process.append(r'C:\krpano\templates\xml\skin\vtourskin.xml')

for base in [r'e:\CODE\JAVA\VR-Panorama\VRimage', r'e:\CODE\JAVA\VR-Panorama\VRvideo']:
    if os.path.isdir(base):
        for root, dirs, fs in os.walk(base):
            for f in fs:
                if f.lower() == 'vtourskin.xml':
                    files_to_process.append(os.path.join(root, f))

modified = 0
repl = 0
for f in files_to_process:
    try:
        with open(f, 'r', encoding='utf-8') as fp:
            content = fp.read()
        orig = content
        # 1. 如果存在 design_bgshadow="..."，替换为 design_bgshadow="0"
        if 'design_bgshadow="' in content:
            m1 = len(re.findall(r'design_bgshadow="[^"]*"', content))
            content = re.sub(r'design_bgshadow="[^"]*"', 'design_bgshadow="0"', content)
            repl += m1
        else:
            # 不存在则在 design_bgroundedge 属性后面插入 design_bgshadow="0"
            content_new = re.sub(
                r'(design_bgroundedge="[^"]+")',
                r'\1' + '\n\t               design_bgshadow="0"',
                content,
                count=1
            )
            if content_new != content:
                content = content_new
                repl += 1

        # 2. design_text_shadow="..." -> "0" (如果不是0)
        def _shadow_repl(m):
            if m.group(1) != '0':
                return 'design_text_shadow="0"'
            return m.group(0)
        m2 = sum(1 for m in re.finditer(r'design_text_shadow="([^"]*)"', content) if m.group(1) != '0')
        content = re.sub(r'design_text_shadow="([^"]*)"', _shadow_repl, content)
        repl += m2

        if content != orig:
            with open(f, 'w', encoding='utf-8') as fp:
                fp.write(content)
            modified += 1
            print(f'OK: {f}')
    except Exception as e:
        print(f'ERR {f}: {e}')

print(f'\n=== Done ===\nModified files: {modified}\nTotal replacements: {repl}')
