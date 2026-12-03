# -*- coding: utf-8 -*-
"""从 VuePress 文档 HTML 中提取正文文本"""
import re, html as htmllib, sys
sys.stdout.reconfigure(encoding='utf-8', errors='replace')

def extract(path):
    content = open(path, encoding='utf-8').read()
    # VuePress 主题正文在 <main> 内
    m = re.search(r'<main[^>]*>(.*?)</main>', content, re.DOTALL)
    if not m:
        m = re.search(r'<div class="theme-container">(.*?)</body>', content, re.DOTALL)
    text = m.group(1) if m else content
    # 去掉 script/style
    text = re.sub(r'<(script|style)[^>]*>.*?</\1>', '', text, flags=re.DOTALL)
    # 代码块保留标记
    text = re.sub(r'<pre[^>]*>', '\n```\n', text)
    text = re.sub(r'</pre>', '\n```\n', text)
    text = re.sub(r'<br\s*/?>', '\n', text)
    text = re.sub(r'</(p|div|h1|h2|h3|h4|li|tr)>', '\n', text)
    text = re.sub(r'<h([1-4])[^>]*>', lambda m: '\n' + '#' * int(m.group(1)) + ' ', text)
    text = re.sub(r'<li[^>]*>', '\n- ', text)
    text = re.sub(r'<[^>]+>', '', text)
    text = htmllib.unescape(text)
    # 压缩空行
    text = re.sub(r'\n{3,}', '\n\n', text)
    return text.strip()

for name in ['base', 'dialogue', 'bg-and-figure', 'audio', 'animation', 'special-effect', 'variable', 'scenes', 'video']:
    t = extract(f'_docs_{name}.html')
    open(f'_docs_{name}.md', 'w', encoding='utf-8').write(t)
    print(name, len(t), 'chars')
