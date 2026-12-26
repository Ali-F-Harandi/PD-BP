"""Check the real native/cross package and keep its architecture-specific name."""
from pathlib import Path
import subprocess,sys,tempfile,zipfile
binary=Path(sys.argv[1]).resolve()
options=sys.argv[2:];extra=6 if '--dsperate' in options else 0
# Stand-in cores: the binary's own bytes (the package checks a core's architecture, not what it does).
cores=Path(tempfile.mkdtemp(prefix='pd-cores-'))
for c in ('pokedaisy_gba_libretro.so','pokedaisy_gbc_libretro.so'):(cores/c).write_bytes(binary.read_bytes())
options+=['--core',str(cores/'pokedaisy_gba_libretro.so'),'--core',str(cores/'pokedaisy_gbc_libretro.so')]
extra+=8 # the two cores, armGBA's and zlib's licenses, the three fonts' and stb_truetype's
arch=int.from_bytes(binary.read_bytes()[18:20],'little')
name='pokedaisy-linux-'+{62:'x86_64',183:'aarch64'}[arch]
if '--dsperate' in options:name+='-ds-experiment'
script=Path(__file__).with_name('package.py')
with tempfile.TemporaryDirectory(prefix='pd-linux-package-') as d:
    result=subprocess.run([sys.executable,str(script),*options,str(binary),d],capture_output=True,text=True)
    assert result.returncode==0,result.stderr
    archive=Path(d)/(name+'.zip')
    assert archive.exists() and Path(result.stdout.strip())==archive
    with zipfile.ZipFile(archive) as z:
        assert z.testzip() is None
        names=z.namelist();assert len(names)==12+extra,names
        if '--dsperate' in options:
            assert name+'/DS-EXPERIMENT.md' in names
            assert name+'/licenses/FreeBIOS-BSD.txt' in names
            assert b'DSperate:' in z.read(name+'/SOURCE.txt')
        assert all(n.startswith(name+'/') for n in names)
        assert b'"label": "PokeDaisy"' in z.read(name+'/config.json') and z.read(name+'/icon.png')[:4]==b'\x89PNG'
        assert z.read(name+'/pokedaisy-linux')==binary.read_bytes()
        assert name+'/pokedaisy_gba_libretro.so' in names and name+'/licenses/armGBA-MPL-2.0.txt' in names
        assert b'armGBA: ' in z.read(name+'/SOURCE.txt')
        assert z.getinfo(name+'/launch.sh').external_attr>>16 & 0o111
        assert z.read(name+'/SOURCE.txt').startswith(b'Source: https://pokedaisy.com')
        assert not any(n.lower().endswith(('.gb','.gbc','.gba','.sav','.ss','.srm','.bin')) for n in names)
    before=archive.read_bytes()
    result=subprocess.run([sys.executable,str(script),*options,str(binary),d],capture_output=True,text=True)
    assert result.returncode!=0 and archive.read_bytes()==before
# The PortMaster layout: PokeDaisy.sh beside pokedaisy/, which holds the rest.
pm='pokedaisy-portmaster-'+{62:'x86_64',183:'aarch64'}[arch]
if '--dsperate' in options:pm+='-ds-experiment'
with tempfile.TemporaryDirectory(prefix='pd-linux-package-') as d:
    result=subprocess.run([sys.executable,str(script),'--portmaster',*options,str(binary),d],capture_output=True,text=True)
    assert result.returncode==0,result.stderr
    with zipfile.ZipFile(Path(d)/(pm+'.zip')) as z:
        names=z.namelist();assert len(names)==14+extra,names
        assert z.getinfo(pm+'/PokeDaisy.sh').external_attr>>16 & 0o111
        # The firmware's game list art and PortMaster's entries for it.
        for art in ('cover.png','screenshot.png'):
            assert z.read(pm+'/pokedaisy/'+art)[:4]==b'\x89PNG',art
        info=z.read(pm+'/pokedaisy/gameinfo.xml').decode()
        assert '<path>./PokeDaisy.sh</path>' in info and '<releasedate>' in info,info
        # Only the tags PortMaster's checker knows, and its cover size.
        assert '<thumbnail>' not in info and '<marquee>' not in info,info
        assert z.read(pm+'/pokedaisy/cover.png')[16:24]==(640).to_bytes(4,'big')+(480).to_bytes(4,'big')
        import json
        assert json.loads(z.read(pm+'/pokedaisy/port.json'))['items']==['PokeDaisy.sh','pokedaisy']
        # PortMaster's rules: its README as README.md (its build installs it as pokedaisy.md), one flat licenses/ folder of LICENSE.<component>.txt.
        assert z.read(pm+'/pokedaisy/README.md').startswith(b'## Notes')
        lic=[n[len(pm+'/pokedaisy/licenses/'):] for n in names if n.startswith(pm+'/pokedaisy/licenses/')]
        assert 'LICENSE.PokeDaisy.txt' in lic and 'LICENSE.mGBA-MPL-2.0.txt' in lic,lic
        assert all('/' not in n and n.startswith(('LICENSE.','NOTICE.')) and n.endswith('.txt') for n in lic),lic
        # The binaries are shipped without debug info (PortMaster's checker).
        assert z.read(pm+'/pokedaisy/pokedaisy-linux')[:4]==b'\x7fELF'
        assert not any(b'.debug_info' in z.read(n) for n in names if n.endswith(('pokedaisy-linux','.so')))
        assert pm+'/pokedaisy/pokedaisy_gbc_libretro.so' in names
        assert z.getinfo(pm+'/pokedaisy/pokedaisy-linux').external_attr>>16 & 0o111
        assert not any(n.endswith('launch.sh') for n in names)
        assert all(n==pm+'/PokeDaisy.sh' or n.startswith(pm+'/pokedaisy/') for n in names)
# The aarch64 package's two DS cores: the plain default (DSperate) and the melonDS one the host's DS CORE row picks.
repo=Path(__file__).resolve().parents[1]
if (repo/'third_party/melonds/LICENSE').is_file():
    dsd=cores/'ds';dsd.mkdir()
    plain=dsd/'pokedaisy_ds_libretro.so';plain.write_bytes(binary.read_bytes())
    melon=dsd/'pokedaisy_ds_melonds_libretro.so';melon.write_bytes(binary.read_bytes())
    with tempfile.TemporaryDirectory(prefix='pd-linux-package-') as d:
        result=subprocess.run([sys.executable,str(script),'--core',str(plain),'--core',str(melon),str(binary),d],capture_output=True,text=True)
        assert result.returncode==0,result.stderr
        with zipfile.ZipFile(Path(d)/(name+'.zip')) as z:
            names=z.namelist()
            assert name+'/pokedaisy_ds_libretro.so' in names and name+'/pokedaisy_ds_melonds_libretro.so' in names,names
            assert name+'/licenses/melonDS-GPL-3.0.txt' in names,names
            source=z.read(name+'/SOURCE.txt')
            assert b'melonDS: ' in source and b'DSperate libretro: ' in source,source
else:
    print('note: third_party/melonds is not initialized; the two-DS-core package was not checked')
# PortMaster-New's repository layout: the catalogue files beside the script, the rest in pokedaisy/, no zip.
with tempfile.TemporaryDirectory(prefix='pd-linux-package-') as d:
    result=subprocess.run([sys.executable,str(script),'--portmaster-source',*options,str(binary),d],capture_output=True,text=True)
    assert result.returncode==0,result.stderr
    port=Path(d)/'pokedaisy'
    assert sorted(f.name for f in port.iterdir())==['PokeDaisy.sh','README.md','cover.png','gameinfo.xml','pokedaisy',
                                                     'port.json','screenshot.png'],list(port.iterdir())
    assert not (port/'PokeDaisy.sh').stat().st_mode & 0o111
    assert not (port/'pokedaisy'/'marquee.png').exists() and (port/'pokedaisy'/'pokedaisy-linux').is_file()
    assert not list(Path(d).glob('*.zip'))
print('PASS architecture-specific package, actual executable, license/source records, overwrite refusal and the PortMaster layouts')
