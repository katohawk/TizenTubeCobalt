"""Select the Android entrypoint. Keep all intent filters, metadata and original resources."""
import sys
from pathlib import Path
import xml.etree.ElementTree as ET

base = Path(sys.argv[1])
test = sys.argv[2] == 'test'
ns = 'http://schemas.android.com/apk/res/android'
ET.register_namespace('android', ns)
a = '{' + ns + '}'
file = base / 'AndroidManifest.xml'
doc = ET.parse(file)
manifest = doc.getroot()
package = 'io.gh.reisxd.tizentube.cobalt'
if test:
    package += '.familytest'
else:
    package += '.family'
manifest.set('package', package)
manifest.set(a+'versionName', '2.0.3')
manifest.set(a+'versionCode', '209')
app = manifest.find('application')
app.set(a+'label', '儿童英语' if not test else '儿童英语·测试')
app.set(a+'debuggable', 'false')
activity = next(node for node in app.findall('activity')
                if node.get(a+'name') in ('dev.cobalt.app.MainActivity','dev.cobalt.app.FamilyActivity'))
activity.set(a+'name', 'dev.cobalt.app.FamilyActivity')
for node in app.findall('provider'):
    if node.get(a+'name') == 'androidx.core.content.FileProvider':
        node.set(a+'authorities',package+'.fileprovider')
doc.write(file, encoding='utf-8', xml_declaration=True)
