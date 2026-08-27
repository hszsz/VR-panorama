# -*- coding: utf-8 -*-
"""
测试 Java EiditController 中 applyHotspotsToScene 的等效逻辑，
验证写入后的 tour.xml 是否符合规范。
Python 正则语法与 Java 基本一致，可以用来验证思路正确性。
"""
import re
import os
import sys

def read_file(path):
    with open(path, 'r', encoding='utf-8-sig') as f:
        return f.read()

def escape_xml_attr(value):
    if not value:
        return ""
    return (value.replace("&", "&amp;")
                 .replace("<", "&lt;")
                 .replace(">", "&gt;")
                 .replace('"', "&quot;")
                 .replace("'", "&apos;"))

def sanitize_hotspot_name(id_val):
    if not id_val:
        return "hs_"
    s = re.sub(r"[^a-zA-Z0-9_]", "_", id_val)
    if not s or s[0].isdigit():
        s = "hs_" + s
    if len(s) > 60:
        s = s[:60]
    return s

def build_hotspot_element(hs, index):
    id_val = hs.get("id") or f"hs_{index}_tmp"
    ath = float(hs.get("x", 0))
    atv = float(hs.get("y", 0))
    scale = float(hs.get("z", 1.0))
    if scale <= 0.1:
        scale = 1.0
    safe_name = sanitize_hotspot_name(id_val)
    user_title = hs.get("name") or ""
    style_key = hs.get("style") or ""
    target_scene = hs.get("targetScene") or ""
    tooltip = hs.get("tooltip") or ""

    parts = [f'    <hotspot name="{safe_name}"']
    parts.append(' style="skin_hotspotstyle"')
    parts.append(f' hs_id="{escape_xml_attr(id_val)}"')
    if style_key:
        parts.append(f' hs_style="{escape_xml_attr(style_key)}"')
    if user_title:
        parts.append(f' hs_title="{escape_xml_attr(user_title)}"')
    parts.append(f' ath="{ath:.6f}"')
    parts.append(f' atv="{atv:.6f}"')
    parts.append(f' scale="{scale:.3f}"')
    parts.append(' zoom="false"')
    parts.append(' capture="true"')
    if tooltip:
        parts.append(f' tooltip="{escape_xml_attr(tooltip)}"')
    elif user_title:
        parts.append(f' tooltip="{escape_xml_attr(user_title)}"')
    if target_scene:
        parts.append(f' linkedscene="{escape_xml_attr(target_scene)}"')
    parts.append(" />")
    return "".join(parts)

def apply_hotspots_to_scene(content, scene_name, hotspots):
    if not scene_name:
        return content
    pattern = re.compile(
        r'(<scene\b[^>]*?\bname\s*=\s*"' + re.escape(scene_name) + r'"[^>]*?>)'
        r'([\s\S]*?)'
        r'(</scene\s*>)',
        re.IGNORECASE
    )
    m = pattern.search(content)
    if not m:
        raise ValueError(f"Scene not found: {scene_name}")
    scene_open = m.group(1)
    scene_body = m.group(2)
    scene_close = m.group(3)

    # 移除旧 hotspot
    scene_body = re.sub(r"(?is)\s*<hotspot\b[^>]*>(?:(?!</hotspot>).)*</hotspot\s*>\s*", "\n", scene_body)
    scene_body = re.sub(r"(?is)\s*<hotspot\b[^>]*/>\s*", "\n", scene_body)
    scene_body = re.sub(r"\n{3,}", "\n\n", scene_body)

    # 构建新热点
    hotspots_xml = "\n"
    for i, hs in enumerate(hotspots):
        hotspots_xml += build_hotspot_element(hs, i) + "\n"

    # 插入 </image> 之后
    m_img_end = re.search(r"(</image\s*>)", scene_body)
    if m_img_end:
        scene_body = scene_body.replace(m_img_end.group(1), m_img_end.group(1) + hotspots_xml, 1)
    elif re.search(r"<image\b[^>]*/>", scene_body):
        scene_body = re.sub(r"(<image\b[^>]*/>)", r"\1" + hotspots_xml, scene_body, count=1)
    else:
        scene_body = scene_body + hotspots_xml

    scene_body = re.sub(r"\n{3,}", "\n\n", scene_body)
    replacement = scene_open + scene_body + scene_close
    return content[:m.start()] + replacement + content[m.end():]

def main():
    # 使用实际示例文件测试
    sample_path = r"e:\CODE\JAVA\VR-Panorama\VRimage\body\法意交界勃朗峰\法意交界勃朗峰\tour.xml"
    if not os.path.exists(sample_path):
        print("SKIP: sample tour.xml not found at", sample_path)
        sys.exit(0)

    content = read_file(sample_path)
    print(f"Original size: {len(content)} chars")
    scene1_pat = r'<scene\b.*name="scene_1"'
    has_s1 = bool(re.search(scene1_pat, content))
    print(f"Contains scene_1: {has_s1}")

    # 创建假热点数据
    hotspots = [
        {
            "id": "hs_test_abc123",
            "name": "大厅入口",
            "style": "door-scene",
            "x": 45.123456,
            "y": -12.654321,
            "z": 1.0,
            "targetScene": "scene_2",
            "tooltip": "前往大厅"
        },
        {
            "id": "hs_test_xyz789 & friend",  # 包含特殊字符，测试转义
            "name": '<说明点>"相机"',
            "style": "camera-spot",
            "x": -90.0,
            "y": 0.0,
            "z": 1.2,
            "targetScene": "",
            "tooltip": ""
        }
    ]

    new_content = apply_hotspots_to_scene(content, "scene_1", hotspots)
    print(f"After apply size: {len(new_content)} chars")

    # 验证 scene_1 下有 2 个 hotspot 节点
    # 先单独提取 scene_1 内容
    m = re.search(r'<scene\b.*name="scene_1".*?>([\s\S]*?)</scene>', new_content)
    if not m:
        print("FAIL: scene_1 missing after apply")
        sys.exit(1)
    scene1_body = m.group(1)
    hotspots_in_scene = re.findall(r"<hotspot\b", scene1_body)
    print(f"Hotspot count in scene_1: {len(hotspots_in_scene)} (expected 2)")
    assert len(hotspots_in_scene) == 2, "Expected 2 hotspots in scene_1!"

    # 确认 scene_2 不包含我们的热点（scene 隔离性）
    m2 = re.search(r'<scene\b.*name="scene_2".*?>([\s\S]*?)</scene>', new_content)
    scene2_body = m2.group(1) if m2 else ""
    h_in_s2 = re.findall(r"<hotspot\b", scene2_body)
    print(f"Hotspot count in scene_2: {len(h_in_s2)} (expected 0)")
    assert len(h_in_s2) == 0, "Hotspots leaked into scene_2!"

    # 验证关键属性
    assert 'linkedscene="scene_2"' in scene1_body, "Missing linkedscene=scene_2"
    assert 'hs_style="door-scene"' in scene1_body, "Missing hs_style=door-scene"
    assert 'hs_style="camera-spot"' in scene1_body, "Missing hs_style=camera-spot"
    assert 'ath="45.123456"' in scene1_body, "Missing ath coordinate"
    assert 'atv="-12.654321"' in scene1_body, "Missing atv coordinate"
    assert 'tooltip="前往大厅"' in scene1_body, "Missing tooltip"
    # 特殊字符转义验证
    assert '&apos;' in scene1_body or '&quot;' in scene1_body or '&lt;' in scene1_body, "Missing escape chars"
    # name 安全性验证
    assert 'name="hs_hs_test_abc123"' in scene1_body or 'name="hs_test_abc123"' in scene1_body, "Safe name check"
    # 场景1包含image关闭标签的位置，确认热点在 </image> 之后
    img_end_idx = scene1_body.find("</image>")
    first_hotspot_idx = scene1_body.find("<hotspot ")
    assert img_end_idx < first_hotspot_idx, "Hotspots should be inserted AFTER </image>!"

    print("\n✓ 所有断言通过！写入逻辑正确。")

    # 打印 scene_1 中的 hotspot 行
    print("\n--- scene_1 中的 hotspot 节点示例 ---")
    for line in scene1_body.splitlines():
        if "<hotspot " in line:
            print(line)

    # 写临时文件以便目视检查
    out_path = r"e:\CODE\JAVA\VR-Panorama\target_test_hotspots.xml"
    with open(out_path, "w", encoding="utf-8") as f:
        f.write(new_content)
    print(f"\n完整输出已保存到: {out_path}")

if __name__ == "__main__":
    main()
