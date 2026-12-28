"""The real pokedaisy-linux on the diagnostic ROMs (make_diagnostic.py), headless, over all three cores:
test_host.py BINARY CORES_DIR DIAGNOSTICS_DIR. The GB ROM runs on pokedaisy_gbc and writes a battery-save marker,
which has to reach DATA/saves; the GBA ROM runs on pokedaisy_gba (armGBA) and fills its screen red, which has to
reach the window. The DS ROM fills its top screen green. A second run backs the save up, and the game list draws with no ROM given."""
from pathlib import Path
import os,shutil,struct,subprocess,sys,tempfile,time,zipfile,zlib

binary,cores,diag=(Path(a).resolve() for a in sys.argv[1:4])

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

# POCKET_NO_SEASONAL / POCKET_NO_SETUP: a seasonal theme's window (December's, say) or a new install's first-time setup
# would take the game list's scripted keys.
env=dict(os.environ,POCKET_CORE_DIR=str(cores),SDL_AUDIODRIVER='dummy',POCKET_NO_SEASONAL='1',POCKET_NO_SETUP='1')
env.setdefault('SDL_VIDEODRIVER','dummy');env.setdefault('SDL_RENDER_DRIVER','software')
def run(data,*args):
    r=subprocess.run([str(binary),'--data',str(data),*args],env=env,capture_output=True,text=True,timeout=60)
    assert r.returncode==0,(args,r.returncode,r.stderr[-2000:])
    return r.stderr

with tempfile.TemporaryDirectory(prefix='pd-host-') as d:
    d=Path(d);(d/'roms').mkdir()
    for rom in ('diagnostic.gb','diagnostic.gba','diagnostic.nds'):shutil.copy(diag/rom,d/'roms'/rom)
    # The GB ROM on the mGBA core: its save marker written to DATA/saves.
    run(d,str(d/'roms/diagnostic.gb'),'--frames','120','--shot',str(d/'gb.png'))
    sav=d/'saves/diagnostic.gb.sav';assert sav.exists() and sav.read_bytes()[:1]==b'\x5a',sav
    w,h,bpp,rows=png_pixels(d/'gb.png');assert len({r for r in rows})>1,'the GB frame is one colour'
    # Run again: the save is backed up first.
    run(d,str(d/'roms/diagnostic.gb'),'--frames','10')
    backups=list((d/'saves/pokedaisy-backups').glob('diagnostic.gb.backup-*.sav'));assert len(backups)==1,backups
    # Hotkeys start with no modifier (FAST FORWARD is R2 alone); the checks below hold SELECT for them, so pick it.
    ini=(d/'host.ini').read_text() if (d/'host.ini').exists() else ''
    assert 'hk_modifier=select' not in ini,ini
    (d/'host.ini').write_text(ini.replace('hk_modifier=off\n','')+'hk_modifier=select\nhk_modifier_set=1\n')
    # A save named after the ROM without its extension (another emulator's: pokeblack2.nds -> pokeblack2.sav) is used as it is,
    # for a ROM no other ROM beside it shares the name of.
    shutil.copy(diag/'diagnostic.gb',d/'roms'/'solo.gb')
    (d/'saves/solo.sav').write_bytes(b'\0'*8192)
    run(d,str(d/'roms/solo.gb'),'--frames','120')
    assert (d/'saves/solo.sav').read_bytes()[:1]==b'\x5a','the save named without the ROM extension was not the one written'
    assert not (d/'saves/solo.gb.sav').exists(),'the ROM-named save was made beside the other emulator name'
    # With both names there, the one written last wins (pd_save_path_named): here the ROM-named one, made a few seconds
    # newer, since mtimes are whole seconds and the run before may have written solo.sav in this same one.
    (d/'saves/solo.gb.sav').write_bytes(b'\0'*8192)
    later=(d/'saves/solo.sav').stat().st_mtime+5;os.utime(d/'saves/solo.gb.sav',(later,later))
    run(d,str(d/'roms/solo.gb'),'--frames','120')
    assert (d/'saves/solo.gb.sav').read_bytes()[:1]==b'\x5a','the ROM-named save did not win'
    (d/'roms/solo.gb').unlink()
    # A zipped ROM plays as the ROM inside, its save named after it without its extension (the app's and RetroArch's
    # rule: inside.gb -> inside.sav), or after the zip
    # when only the zip's own name has one; the DS core gets it as a file.
    packed=d/'roms'/'Packed (USA).zip'
    with zipfile.ZipFile(packed,'w',zipfile.ZIP_DEFLATED) as z:z.write(diag/'diagnostic.gb','inside.gb')
    run(d,str(packed),'--frames','120')
    assert (d/'saves/inside.sav').read_bytes()[:1]==b'\x5a','the zipped ROM did not run'
    assert [p.name for p in (d/'unzipped').rglob('*') if p.is_file()]==['inside.gb']
    (d/'saves/inside.sav').unlink();(d/'saves/Packed (USA).sav').write_bytes(b'\0'*8192)
    run(d,str(packed),'--frames','120')
    assert (d/'saves/Packed (USA).sav').read_bytes()[:1]==b'\x5a' and not (d/'saves/inside.sav').exists()
    assert [p.name for p in (d/'unzipped').rglob('*') if p.is_file()]==['Packed (USA).gb']
    (d/'saves/Packed (USA).sav').unlink()
    with zipfile.ZipFile(packed,'w',zipfile.ZIP_DEFLATED) as z:z.write(diag/'diagnostic.nds','inside.nds')
    run(d,str(packed),'--frames','90','--shot',str(d/'ds-zip.png'))
    w,h,bpp,rows=png_pixels(d/'ds-zip.png')
    mid=rows[h//2][(w//2)*bpp:(w//2)*bpp+3]
    assert mid[0]<60 and mid[1]>200 and mid[2]<60,mid
    assert [p.name for p in (d/'unzipped').rglob('*') if p.is_file()]==['inside.nds']
    packed.unlink()
    # diagnostic.gb has diagnostic.gba and .nds beside it: diagnostic.sav could be any of theirs, so it's left alone.
    (d/'saves/diagnostic.gb.sav').rename(d/'saves/diagnostic.sav')
    (d/'saves/diagnostic.sav').write_bytes(b'\0'*8192)
    run(d,str(d/'roms/diagnostic.gb'),'--frames','120')
    assert (d/'saves/diagnostic.sav').read_bytes()==b'\0'*8192,'a save another ROM could own was written'
    assert (d/'saves/diagnostic.gb.sav').read_bytes()[:1]==b'\x5a','the ROM-named save was not made'
    (d/'saves/diagnostic.sav').unlink()
    # A Game Boy cartridge with a clock (MBC3, as Crystal's): the clock is kept after the save, mGBA's layout.
    rtc=bytearray((diag/'diagnostic.gb').read_bytes());rtc[0x147]=0x10;rtc[0x14d]=(-sum(rtc[0x134:0x14d])-25)&255
    (d/'roms/clock.gb').write_bytes(rtc)
    run(d,str(d/'roms/clock.gb'),'--frames','120')
    clock=(d/'saves/clock.sav').read_bytes();assert len(clock)==8192+48 and clock[:1]==b'\x5a',len(clock)
    assert any(clock[8192:]),'the clock bytes are empty'
    # Each run moves the clock behind the save: that alone makes no new backup (only the save data counts).
    run(d,str(d/'roms/clock.gb'),'--frames','10');time.sleep(1.1);run(d,str(d/'roms/clock.gb'),'--frames','10')
    kept=list((d/'saves/pokedaisy-backups').glob('clock.backup-*.sav'));assert len(kept)==1,kept
    # A save shared with the firmware's emulators (SHARED SAVES): its file keeps its size and name.
    gb,srm=d/'firmware/gb',d/'retroarch/gb';gb.mkdir(parents=True);srm.mkdir(parents=True)
    env.update(POCKET_ROM_DIRS=str(gb),POCKET_SAVE_DIRS=str(srm))
    shutil.copy(diag/'diagnostic.gb',gb/'Off.gb');run(d,str(gb/'Off.gb'),'--frames','120')
    assert (d/'saves/Off.sav').exists() and not list(srm.iterdir())
    with (d/'host.ini').open('a') as f:f.write('shared_saves=1\n')
    shutil.copy(diag/'diagnostic.gb',gb/'Shared.gb');(srm/'Shared.srm').write_bytes(b'\0'*8192+b'tail')
    run(d,str(gb/'Shared.gb'),'--frames','120')
    shared=(srm/'Shared.srm').read_bytes();assert shared[:1]==b'\x5a' and len(shared)==8196 and shared[-4:]==b'tail',len(shared)
    assert not list((d/'saves').glob('Shared*')) and not list(srm.glob('*.tmp'))
    assert next((d/'saves/pokedaisy-backups').glob('Shared.gb.backup-*.srm')).read_bytes()[:1]==b'\0'
    # A new one is the core's size, and a compressed one isn't opened.
    shutil.copy(diag/'diagnostic.gb',gb/'Next.gb');run(d,str(gb/'Next.gb'),'--frames','120')
    assert len((srm/'Next.srm').read_bytes())==8192
    shutil.copy(diag/'diagnostic.gb',gb/'Rzip.gb');(srm/'Rzip.srm').write_bytes(b'#RZIPv1#'+b'\0'*60)
    r=subprocess.run([str(binary),'--data',str(d),str(gb/'Rzip.gb'),'--frames','10'],env=env,capture_output=True,text=True,timeout=60)
    assert r.returncode!=0 and not (d/'saves/Rzip.sav').exists() and (srm/'Rzip.srm').read_bytes()[:8]==b'#RZIPv1#'
    # A zipped one, and one without a save yet: RetroArch names it after the ROM inside.
    with zipfile.ZipFile(gb/'Zipped.zip','w') as z:z.write(diag/'diagnostic.gb','Zipped inside.gb')
    run(d,str(gb/'Zipped.zip'),'--frames','120')
    assert (srm/'Zipped inside.srm').read_bytes()[:1]==b'\x5a' and len((srm/'Zipped inside.srm').read_bytes())==8192
    assert not (srm/'Zipped.srm').exists()
    # Its clock is RetroArch's file, left alone while it's the same clock; without one it's PokeDaisy's.
    zero=struct.pack('<q',int(time.time())-5*86400)
    (gb/'Clock.gb').write_bytes(rtc);(srm/'Clock.srm').write_bytes(b'\0'*8192);(srm/'Clock.rtc').write_bytes(zero)
    run(d,str(gb/'Clock.gb'),'--frames','120')
    assert len((srm/'Clock.srm').read_bytes())==8192 and (srm/'Clock.rtc').read_bytes()==zero
    (srm/'Clock.rtc').unlink();(srm/'Clock.srm').unlink();run(d,str(gb/'Clock.gb'),'--frames','120')
    assert len((d/'saves/Clock.gb.rtc').read_bytes())==48 and not (srm/'Clock.rtc').exists()
    # PokeDaisy's save, when there is one, is still the one it plays.
    (d/'saves/Shared.gb.sav').write_bytes(b'\0'*8192);before=(srm/'Shared.srm').read_bytes()
    run(d,str(gb/'Shared.gb'),'--frames','120')
    assert (d/'saves/Shared.gb.sav').read_bytes()[:1]==b'\x5a' and (srm/'Shared.srm').read_bytes()==before
    for k in ('POCKET_ROM_DIRS','POCKET_SAVE_DIRS'):del env[k]
    # The GBA ROM on the armGBA core: its grey / olive one-pixel stripes reach the window.
    log=run(d,str(d/'roms/diagnostic.gba'),'--frames','120','--shot',str(d/'gba.png'))
    w,h,bpp,rows=png_pixels(d/'gba.png')
    row=rows[h//2];seen={tuple(row[i:i+3]) for i in range(0,w*bpp,bpp)}
    assert any(r>120 and g>120 and b>120 for r,g,b in seen) and any(r>120 and g>120 and b<60 for r,g,b in seen),(seen,log[-500:])
    # EXPAND under the status bar: the game's 240x160 whole, at a whole scale, in the room the bar leaves. Sized for the
    # whole window, its last rows were past the bottom edge (a Steam Deck's 1280x800, a Switch's 1280x720).
    bar=d/'bar';(bar/'saves/pokedaisy').mkdir(parents=True);(bar/'saves/pokedaisy/settings.ini').write_text('aspect=1\n')
    window=env.get('POCKET_WINDOW')
    for size in ('1280x800','1280x720'):
        env['POCKET_WINDOW']=size
        run(bar,str(d/'roms/diagnostic.gba'),'--frames','120','--shot',str(bar/'bar.png'))
        w,h,bpp,rows=png_pixels(bar/'bar.png');assert f'{w}x{h}'==size,(w,h,size)
        lit=[y for y in range(64,h) if max(rows[y][(w//2)*bpp:(w//2)*bpp+3])>40]
        assert len(lit)==640 and lit[-1]<h-1,(size,len(lit),lit[:1],lit[-1:])
        assert max(rows[8][(w//2)*bpp:(w//2)*bpp+3])>200,'no status bar over the game'
    if window is None:del env['POCKET_WINDOW']
    else:env['POCKET_WINDOW']=window
    # DS maps the ROM from its path, so it also works above the host's 64 MiB buffer limit.
    with (d/'roms/diagnostic.nds').open('r+b') as nds:nds.truncate(65 << 20)
    # Select DS from the sorted list, save a state through the host menu, and return (QUIT asks: CANCEL, then QUIT). In a
    # DATA folder of its own: the library writes the cores' settings (EXPAND) on its first start, which the runs here
    # mustn't get. Its list view (library.txt), not the grid, whose columns follow the window: the three games are its
    # rows, sorted by file name, so two DOWNs reach the DS one. The DS game sits in a folder of its own (roms/nds), which
    # the list must open (a Switch report on 1.7.1-beta.1: DS games kept in such a folder were never listed).
    lib=d/'library';(lib/'roms'/'nds').mkdir(parents=True)
    for rom in ('diagnostic.gb','diagnostic.gba'):os.link(d/'roms'/rom,lib/'roms'/rom)
    os.link(d/'roms'/'diagnostic.nds',lib/'roms'/'nds'/'diagnostic.nds')
    (lib/'library.txt').write_text('view=0\nsort=0\ngrid=0\n')
    env['POCKET_KEYS']='10:down,20:down,40:a,70:menu,80:down,90:a,100:menu,110:up,120:a,130:down,140:a'
    run(lib,'--frames','65')
    del env['POCKET_KEYS']
    assert (lib/'states/diagnostic.nds.ss').exists(),'DS did not launch from the game list'
    assert not (d/'saves/pokedaisy/settings.ini').exists() or 'aspect=1' not in (d/'saves/pokedaisy/settings.ini').read_text(),\
        "the game list's settings reached the other runs' DATA"
    # CHEATS' IMPORT FILE (GitLab #18): a DS game's codes from a cheat database, through the file window (POCKET_PICK),
    # switched off; then UP reaches ALL CHEATS and A flips it (UP stopped at the first code before). A made-up cart (code
    # ABCE) and a database made by hand in R4's layout: no game's codes.
    ch=d/'cheats-lib';(ch/'roms'/'nds').mkdir(parents=True);(ch/'library.txt').write_text('view=0\nsort=0\ngrid=0\n')
    cart=bytearray(0x40000);cart[0x0C:0x10]=b'ABCE';(ch/'roms'/'nds'/'cheattest.nds').write_bytes(cart)
    db=bytearray(0x300);db[:12]=b'R4 CheatCode';db[0x100:0x104]=b'ABCE';db[0x108:0x10C]=struct.pack('<I',0x200)
    db[0x200:0x208]=b'TestGame';db[0x20C:0x210]=struct.pack('<I',1)
    rec=b'Max money\0\0\0'+struct.pack('<5I',4,0x94000130,0xFFFB0000,1,0x0098967F)
    db[0x230:0x230+4+len(rec)]=struct.pack('<I',len(rec)//4)+rec;(ch/'usrcheat.dat').write_bytes(db)
    env['POCKET_PICK']=str(ch/'usrcheat.dat');env['POCKET_KEYS']='20:b,40:down,50:down,60:a,80:down,90:a,110:up,120:up,130:a'
    run(ch,'--frames','200')
    del env['POCKET_PICK'],env['POCKET_KEYS']
    got=[f.read_text() for f in (ch/'saves/pokedaisy/cheats').glob('*.cheats')]
    assert got==['!disabled\n# Max money\n94000130 FFFB0000\n00000001 0098967F\n'],got
    assert 'cheats=1' in (ch/'saves/pokedaisy/settings.ini').read_text(),'A on ALL CHEATS did nothing'
    # IMPORT SAVE with another emulator's file (pd_save_import.c): a made-up FireRed-coded hack's save with a header before it
    # and a checksum after (a GameShark export's shape) goes in plain, the save that was there backed up; another file is
    # refused and leaves the save alone.
    im=d/'import-lib';(im/'roms'/'gba').mkdir(parents=True);(im/'saves').mkdir();(im/'library.txt').write_text('view=0\nsort=0\ngrid=0\n')
    cart=bytearray(0x40000);cart[0xA0:0xB0]=b'IMPORT TEST\0BPRE';cart[0xB2]=0x96;(im/'roms'/'gba'/'importtest.gba').write_bytes(cart)
    flash=bytearray(b'\xff'*0x20000)
    for n in range(28):
        flash[n*0x1000:n*0x1000+0x1000]=bytes(0xFF4)+struct.pack('<HHII',n%14,0,0x08012025,2+n//14)
    old=b'\x11'*0x20000;isav=im/'saves/importtest.gba.sav';isav.write_bytes(old);(im/'export.sps').write_bytes(b'\x5c'*0x5D+flash+b'\x5c'*4)
    (im/'other.sav').write_bytes(b'\x5c'*0x9000)
    env['POCKET_KEYS']='20:b,40:down,50:down,60:down,70:a,90:a'
    for pick,want in (('other.sav',old),('export.sps',bytes(flash))):
        env['POCKET_PICK']=str(im/pick);run(im,'--frames','140')
        assert isav.read_bytes()==want,('IMPORT SAVE',pick,isav.stat().st_size)
    del env['POCKET_PICK'],env['POCKET_KEYS']
    kept=[f for f in (im/'saves/pokedaisy-backups').glob('importtest.gba.backup-*.sav')]
    assert len(kept)==1 and kept[0].read_bytes()==old,kept
    run(d,str(d/'roms/diagnostic.nds'),'--frames','90','--shot',str(d/'ds.png'))
    w,h,bpp,rows=png_pixels(d/'ds.png')
    mid=rows[h//2][(w//2)*bpp:(w//2)*bpp+3]
    assert mid[0]<60 and mid[1]>200 and mid[2]<60,mid
    # L2 must reach DS Companion even though GB/GBA use that button for host rewind.
    env['POCKET_KEYS']='25:l2'
    run(d,str(d/'roms/diagnostic.nds'),'--frames','55','--shot',str(d/'ds-companion.png'))
    del env['POCKET_KEYS']
    _,_,_,companion=png_pixels(d/'ds-companion.png')
    assert companion!=rows,'L2 did not open the DS Companion'
    env['POCKET_KEYS']='25:r2'
    run(d,str(d/'roms/diagnostic.nds'),'--frames','55','--shot',str(d/'ds-bottom.png'))
    del env['POCKET_KEYS']
    w,h,bpp,bottom=png_pixels(d/'ds-bottom.png')
    assert min(bottom[h//2][(w//2)*bpp:(w//2)*bpp+3])>200,'R2 did not switch to the DS bottom screen'
    for chord in ('r2','l2'):
        env['POCKET_KEYS']=f'25:select:4,26:{chord}:12'
        run(d,str(d/'roms/diagnostic.nds'),'--frames','55','--shot',str(d/'ds-chord.png'))
        del env['POCKET_KEYS']
        _,_,_,chord_rows=png_pixels(d/'ds-chord.png')
        # The host can overlay a rewind-disabled notice. The DS game remains on its top screen.
        r,g,b=chord_rows[3*h//8][(w//2)*bpp:(w//2)*bpp+3]
        assert r<60 and g>100 and b<60,chord
    # A package can carry a second DS core beside the default one (the handheld's melonDS with real EXPAND): DS CORE in
    # the menu picks it, the choice stays in host.ini for the next start, and each core's save states are its own file.
    melon=cores/'pokedaisy_ds_melonds_libretro.so'
    shutil.copy(cores/'pokedaisy_ds_libretro.so',melon)
    if (d/'states').is_dir():
        for ss in (d/'states').glob('diagnostic.nds*.ss'):ss.unlink()
    # The DS core has the host's rows in its SETTINGS (PD_ENV_FRONT_ROWS), so its menu is the short one: RESUME, SAVE
    # STATE, LOAD STATE, SETTINGS, CONTROLLER, then DS CORE: A opens its pick-list, one DOWN picks MELONDS and A applies it.
    env['POCKET_KEYS']='20:menu,'+','.join(f'{30+10*i}:down' for i in range(5))+',90:a,100:down,110:a'
    run(d,str(d/'roms/diagnostic.nds'),'--frames','130')
    del env['POCKET_KEYS']
    assert 'ds_core=melon' in (d/'host.ini').read_text(),(d/'host.ini').read_text()
    env['POCKET_KEYS']='20:menu,30:down,40:a'
    run(d,str(d/'roms/diagnostic.nds'),'--frames','60')
    del env['POCKET_KEYS']
    assert (d/'states/diagnostic.nds.melon.ss').exists(),'the second core did not run (or kept the plain state name)'
    # A second DS core this firmware can't load (a melonDS built for a newer system library): the game still opens, on the
    # default core and its own states.
    melon.write_bytes(b'not a library')
    env['POCKET_KEYS']='20:menu,30:down,40:a'
    run(d,str(d/'roms/diagnostic.nds'),'--frames','60')
    del env['POCKET_KEYS']
    assert (d/'states/diagnostic.nds.ss').exists(),'the game did not fall back to the default DS core'
    melon.unlink()
    # The host menu (Escape) with the keys scripted: DOWN to SAVE STATE, A writes the state file.
    env['POCKET_KEYS']='20:menu,30:down,40:a'
    run(d,str(d/'roms/diagnostic.gb'),'--frames','80')
    del env['POCKET_KEYS']
    assert (d/'states/diagnostic.gb.ss').exists(),'SAVE STATE from the host menu wrote nothing'
    # The host's settings are in the companion's SETTINGS (PD_ENV_FRONT_ROWS): the menu's SETTINGS (three rows down: RESUME,
    # SAVE STATE, LOAD STATE, SETTINGS, QUIT) opens it at them, A/B BUTTONS first; A flips it, saved with the host's settings.
    steps=['menu']+['down']*3+['a','a']
    env['POCKET_KEYS']=','.join(f'{20+10*i}:{k}' for i,k in enumerate(steps))
    run(d,str(d/'roms/diagnostic.gb'),'--frames','150')
    del env['POCKET_KEYS']
    assert 'swap_ab=1' in (d/'host.ini').read_text(),(d/'host.ini').read_text()
    # CLOSE GAME at the end of the companion's SETTINGS: the D-pad reaches it past the last row, and CLOSE (left of CANCEL)
    # ends the game long before its frames are up, so no picture of the last one is written.
    for pick,closes in (('left',True),('right',False)):
        shot=d/'closed.png';shot.unlink(missing_ok=True)
        env['POCKET_KEYS']=f'20:menu,30:down,40:down,50:down,60:a,80:down:400,500:up,510:a,520:{pick},530:a'
        run(d,str(d/'roms/diagnostic.gb'),'--frames','900','--shot',str(shot))
        assert shot.exists() != closes,(pick,'CLOSE GAME left the game open' if closes else 'CANCEL closed the game')
    del env['POCKET_KEYS']
    # F11 toggles fullscreen: the setting flips, and F11 again puts it back. Only on a desktop's display: the host takes
    # F11 for a window (x11, wayland, windows, cocoa), never on SDL's dummy driver, which CI runs on. (A run started
    # fullscreen by POCKET_FULLSCREEN or gamescope goes the other way first.)
    if env.get('SDL_VIDEODRIVER') in ('x11','wayland'):
        was_full='fullscreen=1' in (d/'host.ini').read_text()
        env['POCKET_RAWKEY']='10:1073741892'  # SDLK_F11
        run(d,str(d/'roms/diagnostic.gb'),'--frames','30')
        del env['POCKET_RAWKEY']
        assert ('fullscreen=1' in (d/'host.ini').read_text()) != was_full,(d/'host.ini').read_text()
        env['POCKET_RAWKEY']='10:1073741892'
        run(d,str(d/'roms/diagnostic.gb'),'--frames','30')
        del env['POCKET_RAWKEY']
        assert ('fullscreen=1' in (d/'host.ini').read_text()) == was_full,(d/'host.ini').read_text()
    # HOTKEYS (three rows down): REWIND takes L3; SAVE STATE takes R2, which FAST FORWARD then loses.
    ini=(d/'host.ini').read_text();assert 'hk_ff=r2' in ini and 'hk_rewind=l2' in ini,ini
    steps=['menu']+['down']*3+['a']+['down']*2+['a','down','a','l3','down','a','r2']
    env['POCKET_KEYS']=','.join(f'{20+10*i}:{k}' for i,k in enumerate(steps))
    run(d,str(d/'roms/diagnostic.gb'),'--frames',str(40+10*len(steps)))
    del env['POCKET_KEYS']
    ini=(d/'host.ini').read_text()
    assert 'hk_rewind=l3' in ini and 'hk_savestate=r2' in ini and 'hk_ff=off' in ini and 'hk_loadstate=off' in ini,ini
    # The hotkey requires the modifier: Select + R2 now saves the state.
    (d/'states/diagnostic.gb.ss').unlink()
    env['POCKET_KEYS']='30:r2'
    run(d,str(d/'roms/diagnostic.gb'),'--frames','60')
    assert not (d/'states/diagnostic.gb.ss').exists(),'R2 alone saved a state'
    env['POCKET_KEYS']='25:select:12,30:r2'
    run(d,str(d/'roms/diagnostic.gb'),'--frames','60')
    del env['POCKET_KEYS']
    assert (d/'states/diagnostic.gb.ss').exists(),'the SAVE STATE hotkey wrote nothing'
    # LINK PLAY's pair file: both games in the picture, side by side in a wide window, stacked once it's a square one.
    (d/'roms/pair.gba2').write_text(f"{d/'roms/diagnostic.gba'}\n{d/'roms/diagnostic.gba'}\n")
    window=env.get('POCKET_WINDOW');env['POCKET_WINDOW']='1280x720' # an old SDL's dummy screen opens a square one
    log=run(d,str(d/'roms/pair.gba2'),'--frames','120','--shot',str(d/'pair.png'))
    assert 'LINK PLAY: 2 players' in log and 'Frame: 480x160' in log,log
    if window is None:del env['POCKET_WINDOW']
    else:env['POCKET_WINDOW']=window
    w,h,bpp,rows=png_pixels(d/'pair.png')
    assert all(min(rows[h//2][w*at//4*bpp:w*at//4*bpp+2])>120 for at in (1,3)),'a linked game is not in the picture'
    env['POCKET_RESIZE']='40:720x720'
    run(d,str(d/'roms/pair.gba2'),'--frames','120','--shot',str(d/'pair.png'))
    del env['POCKET_RESIZE']
    w,h,bpp,rows=png_pixels(d/'pair.png')
    assert (w,h)==(720,720) and all(min(rows[h*at//4][w//2*bpp:w//2*bpp+2])>120 for at in (1,3)),'the linked games did not stack'
    assert max(rows[h//2][40*bpp:40*bpp+3])<30,'the stacked games are not at their own shape'
    # No ROM: the game list (its own DATA folder again).
    run(lib,'--frames','5','--shot',str(d/'list.png'));png_pixels(d/'list.png')
    # A ROM no core plays is refused, not crashed on.
    (d/'roms/bad.txt').write_text('x')
    r=subprocess.run([str(binary),'--data',str(d),str(d/'roms/bad.txt'),'--frames','5'],env=env,capture_output=True,text=True,timeout=60)
    assert r.returncode==1 and 'Unsupported ROM' in r.stderr,r.stderr
print('host ok')
