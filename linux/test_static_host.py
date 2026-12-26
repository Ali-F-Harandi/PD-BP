"""pokedaisy-linux built with POCKET_STATIC_CORES (the cores linked in, the Switch build's way:
docs/plans/switch-port.md), headless on the diagnostic ROMs: test_static_host.py BINARY DIAGNOSTICS_DIR CORE_OBJECT...
No core file is anywhere near it: the GB ROM writes its save marker, the GBA ROM's stripes reach the window (mGBA plays
.gba there) and a zipped GB ROM plays. With the DS core linked in (POCKET_STATIC_DS) the DS diagnostic cart's green top
screen reaches the window, in two runs; without it a DS ROM is turned away. Each core object's only
defined globals are its renamed entry points (pd_gbc_retro_* / pd_ds_retro_* / pd_dsi_retro_* / pd_dsp_retro_*) and the C++ standard library's
instantiations, so its emulator and its copy of 3ds/core never meet the host's or the other core's."""
from pathlib import Path
import fnmatch,os,re,shutil,struct,subprocess,sys,tempfile,zipfile,zlib

def png_pixels(path):
    data=path.read_bytes();assert data[:8]==b'\x89PNG\r\n\x1a\n',path
    pos,idat=8,b''
    while pos<len(data):
        n,kind=struct.unpack('>I4s',data[pos:pos+8]);body=data[pos+8:pos+8+n];pos+=12+n
        if kind==b'IHDR':w,h,depth,color=struct.unpack('>IIBB',body[:10])
        if kind==b'IDAT':idat+=body
    assert depth==8 and color in (2,6),(depth,color)
    bpp=3 if color==2 else 4;raw=zlib.decompress(idat);stride=w*bpp;rows=[];prev=bytearray(stride)
    for y in range(h):
        f=raw[y*(stride+1)];line=bytearray(raw[y*(stride+1)+1:(y+1)*(stride+1)])
        for i in range(stride):
            a=line[i-bpp] if i>=bpp else 0;b=prev[i];c=prev[i-bpp] if i>=bpp else 0
            if f==1:line[i]=(line[i]+a)&255
            elif f==2:line[i]=(line[i]+b)&255
            elif f==3:line[i]=(line[i]+(a+b)//2)&255
            elif f==4:
                p=a+b-c;pa,pb,pc=abs(p-a),abs(p-b),abs(p-c)
                line[i]=(line[i]+(a if pa<=pb and pa<=pc else b if pb<=pc else c))&255
        rows.append(bytes(line));prev=line
    return w,h,bpp,rows

binary,diag=(Path(a).resolve() for a in sys.argv[1:3])
cores=[Path(a).resolve() for a in sys.argv[3:]]
with_ds=any(c.name=='pokedaisy_ds_core.o' for c in cores)

nm=os.environ.get('NM','nm')
for core in cores:
    prefix={'pokedaisy_ds_core.o':'pd_ds_retro_','pokedaisy_dsi_core.o':'pd_dsi_retro_',
            'pokedaisy_dsp_core.o':'pd_dsp_retro_'}.get(core.name,'pd_gbc_retro_')
    syms=subprocess.run([nm,'-g','--defined-only',str(core)],capture_output=True,text=True,check=True).stdout
    names={line.split()[-1] for line in syms.splitlines() if line.strip()}
    assert prefix+'init' in names,(core,sorted(names)[:10])
    # The C++ standard library's instantiations stay global on purpose (libretro/core_object_shared.syms).
    shared=[l.strip() for l in (Path(__file__).resolve().parents[1]/'libretro/core_object_shared.syms').read_text().splitlines() if l.strip()]
    own=[n for n in names if not n.startswith(prefix) and not any(fnmatch.fnmatchcase(n,p) for p in shared)]
    assert not own,(core,sorted(own)[:20])

with tempfile.TemporaryDirectory(prefix='pd-static-') as d:
    d=Path(d);(d/'roms').mkdir();(d/'no-cores').mkdir()
    env=dict(os.environ,POCKET_CORE_DIR=str(d/'no-cores'),SDL_AUDIODRIVER='dummy')
    env.setdefault('SDL_VIDEODRIVER','dummy');env.setdefault('SDL_RENDER_DRIVER','software')
    def run(*args,ok=True):
        r=subprocess.run([str(binary),'--data',str(d),*args],env=env,capture_output=True,text=True,timeout=60)
        assert (r.returncode==0)==ok,(args,r.returncode,r.stderr[-2000:])
        return r.stderr
    for rom in ('diagnostic.gb','diagnostic.gba'):shutil.copy(diag/rom,d/'roms'/rom)
    (d/'roms/diagnostic.nds').write_bytes(b'\0'*0x200) # the real cart below when the DS core is linked in
    run(str(d/'roms/diagnostic.gb'),'--frames','120','--shot',str(d/'gb.png'))
    assert (d/'saves/diagnostic.gb.sav').read_bytes()[:1]==b'\x5a','the GB save marker'
    w,h,bpp,rows=png_pixels(d/'gb.png');assert len(set(rows))>1,'the GB frame is one colour'
    log=run(str(d/'roms/diagnostic.gba'),'--frames','120','--shot',str(d/'gba.png'))
    w,h,bpp,rows=png_pixels(d/'gba.png')
    row=rows[h//2];seen={tuple(row[i:i+3]) for i in range(0,w*bpp,bpp)}
    assert any(r>120 and g>120 and b>120 for r,g,b in seen) and any(r>120 and g>120 and b<60 for r,g,b in seen),(seen,log[-500:])
    # The game list opens the folders in DATA/roms (a Switch report on 1.7.1-beta.1: games kept in roms/nds were never
    # listed): a DATA of its own whose one game sits in roms/gb, started with A, then QUIT from the host's menu.
    lib=d/'library';(lib/'roms'/'gb').mkdir(parents=True)
    shutil.copy(diag/'diagnostic.gb',lib/'roms'/'gb'/'listed.gb')
    (lib/'library.txt').write_text('view=0\nsort=0\ngrid=0\n')
    env['POCKET_KEYS']='10:a,160:menu,170:up,180:a,190:down,200:a';env['POCKET_NO_SEASONAL']='1';env['POCKET_NO_SETUP']='1' # no holiday theme's ask or first-time setup over the list
    r=subprocess.run([str(binary),'--data',str(lib),'--frames','30'],env=env,capture_output=True,text=True,timeout=60)
    del env['POCKET_KEYS'],env['POCKET_NO_SEASONAL'],env['POCKET_NO_SETUP']
    assert 'game: listed.gb' in r.stderr,('a game in roms/gb did not start from the game list',r.stderr[-1500:],
        sorted(str(p.relative_to(lib)) for p in lib.rglob('*') if p.is_file()))
    packed=d/'roms'/'Packed.zip'
    with zipfile.ZipFile(packed,'w',zipfile.ZIP_DEFLATED) as z:z.write(diag/'diagnostic.gb','inside.gb')
    run(str(packed),'--frames','120')
    assert (d/'saves/inside.sav').read_bytes()[:1]==b'\x5a','the zipped ROM'
    if with_ds:
        shutil.copy(diag/'diagnostic.nds',d/'roms/diagnostic.nds')
        # With the fallback build linked in (pokedaisy_dsi_core.o), a run on it too: POCKET_DS_INTERP picks it there.
        runs=[('ds.png',{}),('ds-again.png',{})]
        if any(c.name=='pokedaisy_dsi_core.o' for c in cores):runs.append(('ds-interp.png',{'POCKET_DS_INTERP':'1'}))
        runs=[(shot,extra,'','pokedaisy_ds_') for shot,extra in runs]
        # And DSperate beside it (pokedaisy_dsp_core.o), DS CORE's other choice: from host.ini, and as a test run asks.
        # An old ds_core=dsperate line, which every Switch install has, still means melonDS.
        if any(c.name=='pokedaisy_dsp_core.o' for c in cores):
            runs+=[('ds-old-ini.png',{},'ds_core=dsperate\n','pokedaisy_ds_libretro'),
                ('ds-dsperate.png',{},'switch_ds_core=dsperate\n','pokedaisy_ds_dsperate_libretro'),
                ('ds-asked.png',{'POCKET_DS_CORE':'dsperate'},'','pokedaisy_ds_dsperate_libretro')]
        for shot,extra,ini,core in runs:
            env.update(extra)
            (d/'host.ini').write_text(ini)
            log=run(str(d/'roms/diagnostic.nds'),'--frames','90','--shot',str(d/shot))
            for k in extra:del env[k]
            assert 'core: '+core in log,(shot,log[-600:])
            w,h,bpp,rows=png_pixels(d/shot)
            seen={tuple(rows[y][(w//2)*bpp:(w//2)*bpp+3]) for y in range(h)}
            assert any(r<60 and g>200 and b<60 for r,g,b in seen),(shot,sorted(seen)[:8],log[-600:])
    else:
        log=run(str(d/'roms/diagnostic.nds'),'--frames','30',ok=False)
        assert re.search('Unsupported ROM',log),log[-500:]
print('static host: ok', 'with DS' if with_ds else 'GB / GBA only')
