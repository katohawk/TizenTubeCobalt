"""Validate the offline catalog, launcher assets, and the unmodified upstream runtime."""
import hashlib
import json
import sys
from pathlib import Path
from zipfile import ZipFile

def digest(data):
    return hashlib.sha256(data).hexdigest()

with ZipFile(sys.argv[1]) as app, ZipFile(sys.argv[2]) as player:
    for name in player.namelist():
        if name.endswith(('.so', '.dex', '.pak')):
            assert digest(app.read(name)) == digest(player.read(name)), name
    assert 'classes4.dex' in app.namelist()
    catalog = json.loads(app.read('assets/abc/rachel.json'))
    assert catalog['playlistId'] == 'PLEeIyWKd-HQ5v6REj7_NqRzhkYBJJMX6b'
    ids = [row['videoId'] for row in catalog['episodes']]
    assert len(ids) == len(set(ids)) == 40
    assert digest(('\n'.join(ids)+'\n').encode()) == 'fc393358774bfdfe1314af392f226265358c37de9b2d82e4eb7436aeb857f5ff'
    for video in ids:
        data = app.read(f'assets/abc/covers/ep_{video}.webp')
        assert data[0:4] == b'RIFF' and data[8:12] == b'WEBP'
    banners = [name for name in app.namelist()
               if name.startswith('res/drawable') and name.endswith('/app_banner')]
    assert len(banners) == 5, banners
    for name in banners:
        folder = name.split('/')[1]
        dpi = folder.split('-')[1] if '-' in folder else 'mdpi'
        assert app.read(name) == Path('icons/banner-' + dpi + '.png').read_bytes(), name
    for dpi in ('mdpi','hdpi','xhdpi','xxhdpi','xxxhdpi'):
        assert app.read('res/mipmap-' + dpi + '/ic_app') == Path('icons/' + dpi + '.png').read_bytes()
print('Verified 40 episodes, five banners, five icons and original Cobalt binaries')
