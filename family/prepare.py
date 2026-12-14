"""Prepare the 40 thumbnails on the build machine. No API keys or account needed."""
import concurrent.futures
import json
from pathlib import Path
import re
import subprocess
import tempfile

root = Path('assets/abc')
covers = root / 'covers'
covers.mkdir(exist_ok=True)
items = json.loads((root / 'rachel.json').read_text())['episodes']
ids = [item['videoId'] for item in items]
if len(set(ids)) != len(ids) or not all(re.fullmatch(r'[A-Za-z0-9_-]{11}', vid) for vid in ids):
    raise ValueError('Invalid or duplicate video ID')

def prepare(vid):
    out = covers / ('ep_' + vid + '.webp')
    if out.is_file() and out.read_bytes()[8:12] == b'WEBP':
        return
    with tempfile.TemporaryDirectory(dir=covers) as work:
        image = Path(work) / 'cover.jpg'
        target = Path(work) / 'cover.webp'
        for variant, crop in [('maxresdefault', []), ('sddefault', ['-crop','0','60','640','360']), ('mqdefault', [])]:
            url = f'https://i.ytimg.com/vi/{vid}/{variant}.jpg'
            result = subprocess.run(['curl','-fsSL','--max-time','25','--retry','2',url,'-o',image])
            if result.returncode:
                continue
            subprocess.run(['cwebp','-quiet',*crop,'-resize','640','360','-q','85',image,'-o',target],check=True)
            target.replace(out)
            return
        raise RuntimeError('No usable thumbnail for ' + vid)

with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
    list(pool.map(prepare, ids))
