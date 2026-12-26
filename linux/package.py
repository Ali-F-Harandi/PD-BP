"""Package the Linux executable, the libretro cores it loads (--core, beside it) and their license notices, never
game data.

--portmaster lays it out as a PortMaster port instead: PokeDaisy.sh beside a pokedaisy/ folder, as PortMaster installs
it. --portmaster-source writes the same port unzipped the way PortMaster's repositories (PortMaster-New, Multiverse) keep it (port.json, README.md,
gameinfo.xml and the pictures beside PokeDaisy.sh: its build moves them into pokedaisy/), for a pull request there."""
from pathlib import Path
import argparse, os, shutil, subprocess, zipfile
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('binary',type=Path);p.add_argument('output',type=Path)
p.add_argument('--portmaster',action='store_true',help='a PortMaster port: PokeDaisy.sh + pokedaisy/')
p.add_argument('--portmaster-source',action='store_true',help='the port as ports/pokedaisy/ in a PortMaster repository, no zip')
p.add_argument('--dsperate',action='store_true',help='label the opt-in DS experiment and include its notices')
p.add_argument('--ds-engine',choices=('dsperate','melon'),default='dsperate',help='the engine of the plain pokedaisy_ds core; a *_melonds_* core is always melonDS')
p.add_argument('--core',type=Path,action='append',default=[],help='a core to ship beside the binary (pokedaisy_gba / _gbc / _ds)')
a=p.parse_args();repo=Path(__file__).resolve().parents[1]
if a.portmaster_source:a.portmaster=True
ds_cores=[c for c in a.core if '_ds_' in c.name]
if a.ds_engine=='melon' and not ds_cores:p.error('--ds-engine melon needs a pokedaisy_ds_libretro.so core')
# The plain pokedaisy_ds core is the package's default; a *_melonds_* core beside it is the handheld's optional
# melonDS (real EXPAND), and then the plain one is DSperate, which sits in every aarch64 package.
melon_named=any('_melonds_' in c.name for c in ds_cores)
dsperate_named=any('_dsperate_' in c.name for c in ds_cores)
plain_ds=any('_ds_' in c.name and '_melonds_' not in c.name and '_dsperate_' not in c.name for c in ds_cores)
ds_melon=melon_named or (plain_ds and a.ds_engine=='melon')
ds_dsperate=dsperate_named or (plain_ds and (melon_named or a.ds_engine=='dsperate'))
header=a.binary.read_bytes()[:20]
if header[:6] != b'\x7fELF\x02\x01':p.error('Expected a 64-bit little-endian Linux ELF')
arch=int.from_bytes(header[18:20],'little')
if arch not in (62,183):p.error('Supported package targets: x86_64 or AArch64')
for c in a.core:
    h=c.read_bytes()[:20]
    if h[:6]!=header[:6] or h[18:20]!=header[18:20]:p.error(f'{c}: not a core for the binary\'s architecture')
name=('pokedaisy-portmaster-' if a.portmaster else 'pokedaisy-linux-')+('aarch64' if arch==183 else 'x86_64')
if a.dsperate:
    if b'DSperate %s' not in a.binary.read_bytes():p.error('Expected a POCKET_DSPERATE build')
    name+='-ds-experiment'
if a.portmaster_source:name='pokedaisy'
a.output.mkdir(parents=True,exist_ok=True);top=a.output/name
top.mkdir() # Refuse to overwrite an earlier package.
# A PortMaster port is its launcher in the ports folder beside the port's own folder.
dest=top/'pokedaisy' if a.portmaster else top
dest.mkdir(exist_ok=True)
launcher=(repo/'linux/portmaster/PokeDaisy.sh',top/'PokeDaisy.sh') if a.portmaster else (repo/'linux/launch.sh',dest/'launch.sh')
licenses=dest/'licenses';licenses.mkdir()
# PortMaster wants its own README (its wiki page; its build installs it as pokedaisy.md) and every license in licenses/.
docs=[(repo/'linux/portmaster/README.md',dest/'README.md'),(repo/'LICENSE',licenses/'LICENSE.PokeDaisy.txt'),
      (repo/'NOTICE',licenses/'NOTICE.PokeDaisy.txt')] if a.portmaster else \
     [(repo/'linux/README.md',dest/'README.md'),(repo/'LICENSE',dest/'LICENSE'),(repo/'NOTICE',dest/'NOTICE')]
for source,target in [(a.binary,dest/'pokedaisy-linux'),launcher,*docs]:
    shutil.copy2(source,target)
(dest/'pokedaisy-linux').chmod(0o755);launcher[1].chmod(0o755)
dolphin_license=None;dolphin_license_name='Dolphin-GPL-2.0.txt'
for c in a.core:
    shutil.copy2(c,dest/c.name)
    if c.name=='dolphin_libretro.so':
        # Dolphin reads its per-game settings and system files from dolphin-emu/Sys beside the core.
        sys_dir=c.parent/'Sys'
        if not sys_dir.is_dir():p.error(f'{c}: Dolphin needs the Sys folder beside the core (run linux/fetch-dolphin.sh)')
        shutil.copytree(sys_dir,dest/'dolphin-emu'/'Sys')
        if (c.parent/'COPYING-GPL-2.0.txt').is_file():dolphin_license=c.parent/'COPYING-GPL-2.0.txt'
        elif (c.parent/'COPYING').is_file():dolphin_license=c.parent/'COPYING';dolphin_license_name='Dolphin-COPYING.txt'
if a.portmaster:
    # PortMaster's checker refuses debug info in a port's binaries (the DS core carried 13.6 MB of it).
    elves=[dest/'pokedaisy-linux',*(dest/c.name for c in a.core if c.suffix=='.so')]
    tool=next((t for t in (os.environ.get('STRIP'),'llvm-strip','aarch64-linux-gnu-strip','/opt/homebrew/opt/llvm/bin/llvm-strip')
               if t and shutil.which(t)),None)
    if tool:
        for f in elves:subprocess.run([tool,'--strip-debug',str(f)],check=True)
    elif any(b'.debug_info' in f.read_bytes() for f in elves):p.error('debug info in a binary: install llvm-strip or set STRIP')
if not a.portmaster:
    # The TrimUI menu's app entry (Apps/<folder>/config.json): its name and its icon (linux/make_icon.py).
    shutil.copy2(repo/'linux/icon.png',dest/'icon.png')
    (dest/'config.json').write_text('{\n  "label": "PokeDaisy",\n  "icon": "icon.png",\n  "iconsel": "icon.png",\n'
                                    '  "launch": "launch.sh",\n  "description": "Pokemon companion and emulator"\n}\n')
else:
    # The firmware's game list (EmulationStation) shows a port by its art: PortMaster puts gameinfo.xml's entry into the
    # ports folder's gamelist.xml, port.json is its catalogue entry. Our own art (linux/portmaster/make_art.py), no game's.
    for art in ('cover.png','screenshot.png'):
        shutil.copy2(repo/'linux/portmaster'/art,dest/art)
    desc=('The PokeDaisy companion beside your Pokemon games on one screen: party, bag, map, guide and Pokedex read live '
          'from the game, a HUD over the overworld, EXPAND to the screen\'s edges and a quick menu (the PC, flying to a town, '
          'the keep-away spray). '
          'GBA, Game Boy and DS games; bring your own.')
    (dest/'gameinfo.xml').write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n<gameList>\n  <game>\n    <path>./PokeDaisy.sh</path>\n'
        '    <name>PokeDaisy</name>\n    <desc>'+desc.replace('&','&amp;').replace("'",'&apos;')+'</desc>\n'
        '    <developer>PokeDaisy</developer>\n    <publisher>PokeDaisy</publisher>\n    <genre>Utility</genre>\n'
        '    <image>./pokedaisy/screenshot.png</image>\n'
        # PokeDaisy's first release (v1.0.4).
        '    <releasedate>20261006T000000</releasedate>\n  </game>\n</gameList>\n')
    import json
    # PortMaster-New's current port.json (its tools/libs/util.py defaults; PortMaster's build fills in the images).
    (dest/'port.json').write_text(json.dumps({
        'version':4,'name':'pokedaisy.zip','items':['PokeDaisy.sh','pokedaisy'],'items_opt':[],
        'attr':{'title':'PokeDaisy','porter':['Lidor'],'desc':desc,'desc_md':None,
                'inst':'Ready to run. Dump your own GBA, Game Boy or DS cartridge with a cartridge reader and put the file in '
                'ports/pokedaisy/roms or the firmware\'s ROM folders.',
                'inst_md':None,'genres':['other'],'image':None,'rtr':True,'exp':False,'runtime':[],'store':[],
                'availability':'full','reqs':[],'arch':['aarch64' if arch==183 else 'x86_64'],'min_glibc':''}},indent=2)+'\n')
for path,license_name in [('LICENSE','mGBA-MPL-2.0.txt'),('src/third-party/blip_buf/license.txt','blip_buf-LGPL-2.1.txt'),('src/third-party/inih/LICENSE.txt','inih-BSD.txt')]:
    shutil.copy2(repo/'third_party/mgba'/path,licenses/license_name)
(licenses/'PixelOperator.txt').write_text('Pixel Operator by Jayvee Enaguas. CC0. See NOTICE.\n')
if any('_gba_' in c.name for c in a.core):
    # armGBA's own code is MPL 2.0; its Game Boy side (Gambatte, GPL 2.0) is not built into the core.
    shutil.copy2(repo/'third_party/armgba/LICENSES/MPL-2.0.txt',licenses/'armGBA-MPL-2.0.txt')
if dolphin_license:shutil.copy2(dolphin_license,licenses/dolphin_license_name)
# zlib: the armGBA core's, and the host's own (cover art, zipped ROMs).
shutil.copy2(repo/'third_party/zlib/LICENSE',licenses/'zlib.txt')
# The MODERN view's fonts, built into the program (linux/modern/modern.cmake), and stb_truetype, which draws them.
for font in ('Nunito','AtkinsonHyperlegible'):shutil.copy2(repo/f'app/src/main/assets/fonts/LICENSE-{font}.txt',licenses/f'{font}-OFL.txt')
shutil.copy2(repo/'linux/modern/fonts/LICENSE-NotoSansCJK.txt',licenses/'NotoSansCJK-OFL.txt')
shutil.copy2(repo/'linux/modern/stb_truetype-LICENSE.txt',licenses/'stb_truetype.txt')
if ds_dsperate:
    tree=repo/'third_party/dsperate-lr'
    for f in sorted(tree.rglob('*')):
        if f.is_file() and f.name.lower().startswith(('license','copying','notice')):
            dest_notice=licenses/'dsperate-lr'/f.relative_to(tree)
            dest_notice.parent.mkdir(parents=True,exist_ok=True)
            shutil.copy2(f,dest_notice)
if any(c.name=='pokedaisy_3ds_libretro.so' for c in a.core):
    # The 3DS core: Azahar (GPL 2.0 or later) and every external of its tree that carries a license.
    tree=Path(os.environ.get('AZAHAR_DIR',repo/'third_party/azahar'))
    if not (tree/'license.txt').is_file():p.error(f'{tree}: Azahar\'s tree is needed for the 3DS core\'s licenses (AZAHAR_DIR)')
    shutil.copy2(tree/'license.txt',licenses/'Azahar-GPL.txt')
    for d in sorted((tree/'externals').iterdir()):
        for f in sorted(d.glob('*')) if d.is_dir() else []:
            if f.is_file() and f.name.lower().startswith(('license','copying','licence')) and not f.name.endswith('.cfg'):
                (licenses/'azahar-externals').mkdir(exist_ok=True)
                shutil.copy2(f,licenses/'azahar-externals'/f'{d.name}-{f.name}')
    head=(repo/'linux/libretro_vulkan.h').read_text();(licenses/'libretro_vulkan-MIT.txt').write_text(head[:head.index('*/')+2]+'\n')
if ds_melon:
    # The app-engine core: melonDS (GPL 3.0) and the Teakra DSP (MIT) it links.
    shutil.copy2(repo/'third_party/melonds/LICENSE',licenses/'melonDS-GPL-3.0.txt')
    if (repo/'third_party/melonds/src/teakra/LICENSE').is_file():
        shutil.copy2(repo/'third_party/melonds/src/teakra/LICENSE',licenses/'teakra-MIT.txt')
if a.dsperate:
    ds=repo/'third_party/dsperate'
    for source,target in [('LICENSE','DSperate-GPL-3.0.txt'),
            ('src/core/bios/LICENSE.freebios','FreeBIOS-BSD.txt'),
            ('src/core/cart/miniz/LICENSE','miniz-MIT.txt'),
            ('src/core/io/dsi_font/LICENSE-WenQuanYi-MicroHei.txt','WenQuanYi-MicroHei.txt'),
            ('src/core/io/dsi_font/LICENSE-NotoSans-OFL-1.1.txt','NotoSans-OFL-1.1.txt')]:
        shutil.copy2(ds/source,licenses/target)
    shutil.copy2(repo/'linux/dsperate/README.md',dest/'DS-EXPERIMENT.md')
sha=subprocess.check_output(['git','rev-parse','HEAD'],cwd=repo,text=True).strip()
core=subprocess.check_output(['git','rev-parse','HEAD:third_party/mgba'],cwd=repo,text=True).strip()
(dest/'SOURCE.txt').write_text(f'Source: https://pokedaisy.com (the source archive beside each release)\nFork: https://github.com/keeganwhitacre/pokedaisy-brick\nCommit: {sha}\nmGBA: {core}\nBuild: linux/README.md at this commit\n')
if any('_gba_' in c.name for c in a.core):
    agba=subprocess.check_output(['git','rev-parse','HEAD:third_party/armgba'],cwd=repo,text=True).strip()
    with (dest/'SOURCE.txt').open('a') as f:
        f.write(f'armGBA: {agba}\n')
if any(c.name=='dolphin_libretro.so' for c in a.core):
    with (dest/'SOURCE.txt').open('a') as f:
        f.write('Dolphin (libretro): https://github.com/libretro/dolphin a91b1d311d4d57757282e0644a63bfd100d8d232\n')
if ds_dsperate:
    ds_commit=subprocess.check_output(['git','rev-parse','HEAD:third_party/dsperate-lr'],cwd=repo,text=True).strip()
    with (dest/'SOURCE.txt').open('a') as f:
        f.write(f'DSperate libretro: https://github.com/thwonp/dsperate-lr ({ds_commit})\n')
if any(c.name=='pokedaisy_3ds_libretro.so' for c in a.core):
    tree=Path(os.environ.get('AZAHAR_DIR',repo/'third_party/azahar'))
    az=subprocess.check_output(['git','rev-parse','HEAD'],cwd=tree,text=True).strip()
    with (dest/'SOURCE.txt').open('a') as f:
        f.write(f'Azahar: https://github.com/azahar-emu/azahar ({az}) + third_party/patches/azahar-pokedaisy.patch\n')
if ds_melon:
    melon_commit=subprocess.check_output(['git','rev-parse','HEAD:third_party/melonds'],cwd=repo,text=True).strip()
    with (dest/'SOURCE.txt').open('a') as f:
        f.write(f'melonDS: https://github.com/melonDS-emu/melonDS ({melon_commit})\n')
if a.dsperate:
    ds_commit=subprocess.check_output(['git','rev-parse','HEAD'],cwd=repo/'third_party/dsperate',text=True).strip()
    with (dest/'SOURCE.txt').open('a') as f:
        f.write(f'EXPERIMENTAL DS backend: https://github.com/beebono/DSperate\nDSperate: {ds_commit}\nBuild: linux/dsperate/README.md\n')
if a.portmaster:
    # PortMaster: one flat licenses/ folder, a LICENSE.<component>.txt for each.
    for f in sorted(licenses.rglob('*')):
        if not f.is_file() or f.parent==licenses and f.name.startswith(('LICENSE.','NOTICE.')):continue
        parts=[q for q in f.relative_to(licenses).with_suffix('').parts if q not in ('src','core','LICENSE','COPYING')]
        parts[-1:]=[parts[-1].removeprefix('LICENSE-').removeprefix('LICENSE.')] if parts else []
        flat=licenses/('LICENSE.'+'_'.join(parts)+'.txt')
        assert not flat.exists(),flat
        f.rename(flat)
    for d in sorted((d for d in licenses.rglob('*') if d.is_dir()),reverse=True):d.rmdir()
if a.portmaster_source:
    # PortMaster-New's layout: the catalogue files beside the script (its build puts them back into pokedaisy/), the
    # script committed without its run bit (the port's own bit is set again by PokeDaisy.sh).
    for f in ('port.json','gameinfo.xml','screenshot.png','cover.png'):(dest/f).rename(top/f)
    (dest/'README.md').rename(top/'README.md')
    (top/'PokeDaisy.sh').chmod(0o644)
    print(top);raise SystemExit
archive=a.output/(name+'.zip')
with zipfile.ZipFile(archive,'w',zipfile.ZIP_DEFLATED) as z:
    for f in sorted(top.rglob('*')):
        if f.is_file():z.write(f,f.relative_to(a.output))
with zipfile.ZipFile(archive) as z:
    assert z.testzip() is None
    assert not any(n.lower().endswith(('.gb','.gbc','.gba','.nds','.sav','.ss','.srm','.bin'))
               for n in z.namelist() if not n.startswith(name+'/dolphin-emu/Sys/'))
print(archive)
