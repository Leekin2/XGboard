"""Copy an APK, dropping old signatures and adding dex files as the next classesN.dex."""
import re
import sys
import zipfile

src, dst, dexes = sys.argv[1], sys.argv[-1], sys.argv[2:-1]
with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, 'w') as zout:
    names = zin.namelist()
    n = max(int(m.group(1) or 1) for m in (re.fullmatch(r'classes(\d*)\.dex', x) for x in names) if m)
    for info in zin.infolist():
        if info.filename.startswith('META-INF/') and info.filename.split('/')[-1].split('.')[-1] in ('SF', 'RSA', 'EC', 'MF'):
            continue
        zout.writestr(info, zin.read(info.filename), compress_type=info.compress_type)
    for dex in dexes:
        n += 1
        zout.write(dex, f'classes{n}.dex', compress_type=zipfile.ZIP_STORED)  # stored: no inflate in every hooked process
        print(f'{dex} packed as classes{n}.dex')
