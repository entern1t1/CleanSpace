from pathlib import Path
import xml.etree.ElementTree as ET
base=Path(__file__).resolve().parents[1]
gradle=(base/'app/build.gradle').read_text(encoding='utf8')
manifest=ET.parse(base/'app/src/main/AndroidManifest.xml').getroot()
ns='{http://schemas.android.com/apk/res/android}'
app=manifest.find('application')
root=base/'app/src/main/java/com/xz1/cleanspace'
main=(root/'MainActivity.java').read_text(encoding='utf8')
core=(root/'CleanerCore.java').read_text(encoding='utf8')
updater=(root/'ReleaseUpdater.java').read_text(encoding='utf8')
checks=[
    "namespace 'com.xz1.cleanspace'" in gradle and "applicationId 'com.xz1.cleanspace.next'" in gradle,
    "versionCode 7; versionName '1.0.6'" in gradle,
    app.attrib[ns+'label']=='清间·新版',
    app.attrib[ns+'allowBackup']=='false',
    app.find('activity').attrib[ns+'name']=='com.xz1.cleanspace.MainActivity',
    app.find('provider') is None,
    'getFilesDir()' in main and 'getExternalFilesDir(null)' in main and 'getSharedPreferences("prefs",0)' in main,
    'Uri.parse("package:"+getPackageName())' in main and 'getPackageName()' in updater,
    'p.startsWith("com.xz1.")' in main,
    '"com.xz1.cleanspace"' in core and 'p.startsWith("com.xz1.cleanspace.")' in core,
    'ReleaseUpdater.check(this,"CleanSpace",true)' in main,
    'ACTION_DELETE' not in main and 'ACTION_UNINSTALL_PACKAGE' not in main and 'createPackageContext("com.xz1.cleanspace"' not in main,
]
assert all(checks),[i+1 for i,x in enumerate(checks) if not x]
print(len(checks),'side-by-side migration/source safety checks passed')
