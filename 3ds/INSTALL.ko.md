<!-- Made from docs/manual/translations/ko/3ds.md by website/scripts/install-guides.mjs: edit that page, not this file. -->

# 닌텐도 3DS에 설치하기

*PokeDaisy 홈브루 앱을 3DS에 한 단계씩 설치하고, 게임과 세이브 데이터를 넣고, 소리를 켜는 방법이에요.*

[English](INSTALL.md) · [日本語](INSTALL.ja.md) · **한국어** · [Français](INSTALL.fr.md) · [Deutsch](INSTALL.de.md) · [Italiano](INSTALL.it.md) · [Español](INSTALL.es.md) · [Português (Brasil)](INSTALL.pt-br.md) · [Português (Portugal)](INSTALL.pt.md)

웹사이트에서도 볼 수 있어요: https://pokedaisy.com/ko/docs/3ds/

PokeDaisy는 닌텐도 3DS에서도 홈브루 앱으로 실행돼요. 위 화면에서 게임이 돌아가고, 아래 화면(터치스크린)에 컴패니언이 나와요. 게임 라이브러리, 세이브 에디터, 세이브 데이터끼리 교환하는 기능도 있어요. 이 페이지는 커스텀 펌웨어가 설치된 3DS에서 첫 게임을 시작할 때까지 안내해요.

> [!NOTE]
> 3DS 버전은 아직 초기 프리뷰예요. **New 닌텐도 3DS, New 닌텐도 3DS XL, New 닌텐도 2DS XL**에 맞춰 만들었어요. 닌텐도 3DS, 3DS XL, 2DS에서도 실행은 되지만 느릴 수 있어요. 메뉴는 지금은 영어로만 나와요.

![3DS의 PokeDaisy 라이브러리: 위 화면에 커서가 있는 게임, 터치스크린에 게임 목록](../docs/manual/shots/3ds-library.png "라이브러리: 위에는 커서가 있는 게임, 아래에는 내 게임들")

## 필요한 것

- **커스텀 펌웨어(Luma3DS)와 Homebrew Launcher가 설치된 3DS.** 아직 없다면 [3ds.hacks.guide](https://3ds.hacks.guide/)를 따라 하세요. 모든 기기와 시스템 버전에 맞춰 계속 업데이트되는 커뮤니티 가이드이고, 이 페이지에 필요한 것을 모두 준비해 줘요. 다 끝나면 여기로 돌아오세요.
- **SD 카드**와 그걸 읽을 수 있는 컴퓨터(카드를 빼고 싶지 않다면 3DS의 FTP 앱도 괜찮아요).
- **내 게임.** PokeDaisy에는 게임이 들어 있지 않아요. 내가 가진 카트리지에서 직접 추출한 ROM을 사용하세요: `.gba`, `.gb`, `.gbc` 파일이에요.

## 1단계: 앱 받기

1. 컴퓨터에서 [PokeDaisy 릴리스 페이지](https://pokedaisy.com/#download-3ds)를 열어요.
2. 3DS 파일이 있는 가장 새로운 릴리스에서 `pokedaisy.3dsx`를 내려받아요.

## 2단계: SD 카드에 복사하기

1. 3DS 전원을 끄고 SD 카드를 컴퓨터에 넣어요.
2. 카드 맨 위에 있는 `3ds` 폴더를 열어요. 커스텀 펌웨어를 설치할 때 만들어졌어요. 없으면 만들어 주세요.
3. 그 안에 `pokedaisy.3dsx`를 복사해요. 그러면 카드에 `sdmc:/3ds/pokedaisy.3dsx`가 생겨요.

`sdmc:/`는 3DS가 SD 카드의 맨 위를 부르는 이름이에요. 컴퓨터에서 보면 `sdmc:/3ds/`는 그냥 카드의 `3ds` 폴더예요.

> [!TIP]
> HOME 메뉴에서 PokeDaisy를 실행하고 싶다면, 릴리스마다 `pokedaisy.cia`도 있어요. 3DS에서 FBI를 열고(커스텀 펌웨어를 설치할 때 함께 들어가요) **Remote Install**을 고르고 **Scan QR Code**를 고른 뒤 [릴리스 페이지](https://pokedaisy.com/releases/latest#3ds)의 QR 코드를 찍으세요. 아니면 `pokedaisy.cia`를 SD 카드에 복사하고 FBI의 **SD** 목록에서 설치해요. 아래 단계는 똑같고, PokeDaisy는 HOME 메뉴의 아이콘으로 시작해요.

## 3단계: 게임과 세이브 데이터 넣기

1. 카드 맨 위에 `pokedaisy` 폴더를 만들고, 그 안에 `roms` 폴더를 만들어요: `sdmc:/pokedaisy/roms/`. (PokeDaisy를 먼저 한 번 실행하면 둘 다 자동으로 만들어져요.)
2. 게임을 `roms`에 복사해요. 그 안에 폴더를 만들어 나눠도 괜찮아요(예: `roms/gba/`). 압축 파일은 먼저 풀어 주세요. 3DS의 PokeDaisy는 압축하지 않은 `.gba`, `.gb`, `.gbc` 파일만 읽어요. DS 게임은 다른 곳에 넣어요. 아래의 DS 게임 부분을 보세요.
3. 다른 에뮬레이터의 세이브 데이터를 가져온다면, 게임과 같은 이름에 끝을 `.sav`로 해서 `roms` 안의 게임 옆에 두세요: `Pokemon Emerald.gba`는 `Pokemon Emerald.sav`를 읽어요. RetroArch 세이브는 `.srm`으로 끝나니까 `.sav`로 이름을 바꿔 주세요. 혹시 모르니 컴퓨터에도 세이브 데이터 사본을 남겨 두세요.

세이브 데이터가 없으면 게임은 처음부터 시작하고, 게임에서 처음 저장할 때 PokeDaisy가 같은 폴더에 `.sav`를 만들어요.

## 4단계: 소리 켜기

3DS 홈브루는 본체의 사운드 펌웨어를 SD 카드에 복사한 뒤에야 소리를 낼 수 있어요. 한 번만 하면 돼요:

1. SD 카드를 다시 넣고 3DS를 켠 다음, **L**을 누른 채로 십자 버튼 **아래**와 **SELECT**를 눌러 Rosalina 메뉴를 열어요.
2. **Miscellaneous options**를 고르고, **Dump DSP firmware**를 골라요.
3. 메뉴가 닫힐 때까지 **B**를 눌러요.

그러면 `sdmc:/3ds/dspfirm.cdc`가 생겨요. 이게 없으면 게임이 소리 없이 실행돼요. 다른 앱 때문에 전에 해 본 적이 있다면 할 일은 없어요.

## 5단계: PokeDaisy 실행하기

1. Homebrew Launcher를 열어요. 3ds.hacks.guide로 준비한 본체라면 다운로드 플레이에서 열려요.
2. 목록에서 **PokeDaisy**를 골라요.

라이브러리가 열려요. 터치스크린에 게임 목록이, 위 화면에 커서가 있는 게임이 나오고, 한 번 플레이한 게임이면 플레이어, 플레이 시간, 지닌 포켓몬도 보여요. 십자 버튼으로 움직이거나 게임을 터치한 다음 **A**를 누르면 시작해요.

![게임이 없는 첫 실행 화면: 위 화면에 게임을 sdmc:/pokedaisy/roms/에 넣으라고 나와요](../docs/manual/shots/3ds-library-empty.png "아직 게임이 없을 때: 라이브러리가 넣을 곳을 알려 줘요")

라이브러리에 **No games yet**이 나오면, 게임이 `sdmc:/pokedaisy/roms/` 안에 바로 있는지, 이름이 `.gba`, `.gb`, `.gbc`로 끝나는지 확인하세요.

## 조작 방법

| 버튼 | 하는 일 |
| --- | --- |
| **A** | 커서가 있는 게임 플레이 |
| **L** / **R** | 라이브러리 보기 바꾸기: `ALL`, `RECENT`, `GBA`, `GB`, `HACKS`, `DS` |
| **SELECT** | 다음 페이지: 게임, `SAVE EDITOR`, `TRADE SAVES`, `SETTINGS` |
| **START** | PokeDaisy를 닫고 Homebrew Launcher로 돌아가기 |

게임 중에는 게임보이 어드밴스의 버튼이 3DS의 같은 버튼이 되고(슬라이드 패드는 십자 버튼처럼 쓸 수 있어요), 터치스크린이 컴패니언이에요. 그 밖에:

| 버튼 | 하는 일 |
| --- | --- |
| **Y** | 퀵 메뉴: PC, `FLY`, 자전거, 세이브 스테이트, 빨리 감기 등 |
| **X** | 필드에서 버튼을 컴패니언에 넘기기(**X**를 한 번 더 누르면 게임으로 돌아가요) |
| **ZR** | 누르는 동안 빨리 감기(New 3DS) |
| **ZL** | 컴패니언의 이전 탭(New 3DS) |

빨리 감기 중에도 게임 소리는 빠르게 재생되어 들려요. 음악이 더 빠르고 높게 나와요. 소리 없이 빨리 감으려면 컴패니언의 `SETTINGS`에서 `FF MUSIC`을 `OFF`로 하세요.

게임을 끝낼 때는 컴패니언의 `SETTINGS` 맨 아래에 있는 `CLOSE GAME`을 써요. **HOME** 버튼이나 본체를 닫아도 돼요.

메뉴는 영어, 프랑스어, 독일어, 이탈리아어, 스페인어, 포르투갈어, 일본어, 한국어, 중국어로 볼 수 있어요. 라이브러리의 `SETTINGS`(그리고 컴패니언의 `SETTINGS` 맨 아래)에 있는 `LANGUAGE`에서 고르고, `AUTO`는 게임의 언어를, 없으면 3DS의 언어를 따라가요.

![3DS 라이브러리의 SETTINGS 페이지: VIEW, SORT, THEME, DARK MODE, SCREEN, ASPECT와 소리 설정](../docs/manual/shots/3ds-settings.png "라이브러리의 SETTINGS: 모든 게임에 쓰이는 모양과 화면 설정")

## 게임 옆

`VIEW`의 크기에 따라 게임 옆에 자리가 남아요. `SETTINGS` > `SIDE BARS`에서 그 자리에 무엇을 보여 줄지 골라요. `DEFAULT`(게임보이 게임과 GBA 게임의 기본 색), `BLACK`, `WHITE`, `GRAY`, `THEME`(테마의 색), `FLOWERS`(라이브러리의 배경), `GAME, BLURRED`(게임 화면 그림)이 있어요.

그 자리를 쓰려면 `HUD` > `LAYOUT`을 `WINGS`로 바꾸세요. 내 포켓몬, 지도, 그 지역의 야생 포켓몬, 배틀 중에는 상성이 게임 둘레에 나와요. [Wings](https://pokedaisy.com/docs/hud/#wings)를 보세요.

## 플레이할 수 있는 게임

게임보이, 게임보이 컬러, 게임보이 어드밴스 게임이라면 다 실행돼요. 컴패니언은 Android의 PokeDaisy가 아는 게임을 읽어요: FireRed, LeafGreen, Ruby, Sapphire, Emerald, Red, Blue, Yellow, Gold, Silver, Crystal, 그리고 많은 ROM 핵([지원 게임](https://pokedaisy.com/docs/supported-games/)에 목록이 있어요). DS 게임은 PokeDaisy 안에서 실행되지는 않지만, 몇 가지는 라이브러리에 보이고 다른 앱을 통해 시작돼요. 아래의 DS 게임 부분을 보세요.

## DS 게임

Diamond, Pearl, Platinum, HeartGold, SoulSilver, Black, White, Black 2, White 2는 라이브러리의 `DS`에 전용 페이지와 함께 나타나요. 페이지는 영어, 프랑스어, 독일어, 이탈리아어, 스페인어 게임을 읽어요. 일본어나 한국어 게임도 나타나고 `PLAY`로 시작할 수 있지만, 페이지가 저장 데이터를 읽지는 못해요. PokeDaisy가 DS 게임을 직접 실행하지는 않아요. `PLAY`를 누르면 게임을 TWiLight Menu++에 넘기는데, TWiLight Menu++는 3DS에 미리 설치돼 있어야 해요. 게임은 중간에 메뉴 없이 바로 시작돼요.

1. TWiLight Menu++가 없다면 설치하세요. [공식 안내](https://wiki.ds-homebrew.com/twilightmenu/)에 모든 본체용 방법이 있어요.
2. 게임의 `.nds` 파일을 `sdmc:/roms/nds/`에 복사해요. TWiLight Menu++가 찾는 폴더예요. 다음에 PokeDaisy를 열면 라이브러리에 나타나요.
3. 게임을 고르고 **A**를 눌러요. 페이지가 탭 네 개로 열려요(**SELECT**나 터치스크린의 탭으로 바꿔요):

| 탭 | 보여 주는 것 |
| --- | --- |
| `PLAY` | 게임, 내 트레이너, 그리고 TWiLight Menu++에서 게임을 시작하는 `PLAY` 버튼 |
| `PARTY` | 내 파티: 아이콘, 레벨, 체력, 들고 있는 도구. **A**를 누르면 포켓몬의 기술이 열려요 |
| `TRAINER` | 이름, ID, 돈, 플레이 시간, 배지 |
| `BOXES` | PC의 모든 박스. **L**과 **R**로 박스를 바꾸고, **A**로 포켓몬을 열어요 |

페이지는 게임 안에서 마지막으로 저장했을 때의 저장 데이터를 읽어요. 그래서 그 뒤에 잡은 포켓몬은 저장하기 전까지 보이지 않아요. 읽는 건 TWiLight Menu++가 가지고 있는 저장 데이터로, 게임과 이름이 같은 `.sav` 파일이에요. 게임 옆의 `saves` 폴더(또는 바로 옆)에 있어요. PokeDaisy는 읽기만 하고 저장 데이터를 바꾸지 않아요. 이름, 기술, 도구, 아이콘은 내 게임 파일에서 가져오고, 박스에 있는 포켓몬의 레벨은 경험치로 계산해요.

저장 데이터가 아직 없으면 페이지가 그렇게 알려 주고, `PLAY`로는 그대로 게임을 시작할 수 있어요. 게임을 시작하려고 PokeDaisy는 TWiLight Menu++가 이 게임을 바로 시작하도록 설정을 바꾸고, 다음에 PokeDaisy를 열 때 바꾼 설정을 모두 되돌려 놓아요. 처음 바꾸기 전에는 TWiLight Menu++의 원래 설정을 `sdmc:/_nds/TWiLightMenu/`의 `settings.ini.pokedaisy-backup`에 복사해 둬요. 게임이 시작되지 않으면 위 화면에 이유가 나와요. 대부분 TWiLight Menu++가 설치돼 있지 않아서예요. PokeDaisy로는 실행했던 방법 그대로, HOME 메뉴나 Homebrew Launcher에서 돌아오세요.

## SD 카드의 어디에 무엇이 있나요

| 위치 | 들어 있는 것 |
| --- | --- |
| `sdmc:/3ds/pokedaisy.3dsx` | 앱 |
| `sdmc:/3ds/dspfirm.cdc` | 사운드 펌웨어(4단계) |
| `sdmc:/pokedaisy/roms/` | 내 게임과, 각 게임 옆의 `.sav` |
| `sdmc:/roms/nds/` | TWiLight Menu++용 내 DS 게임(과 `saves` 안의 저장 데이터) |
| `sdmc:/_nds/TWiLightMenu/settings.ini.pokedaisy-backup` | PokeDaisy가 처음 DS 게임을 시작하기 전의 TWiLight Menu++ 설정 |
| `sdmc:/pokedaisy/roms/pokedaisy-backups/` | 실행할 때마다 만드는 세이브 사본, 게임마다 최신 10개 |
| `sdmc:/pokedaisy/states/` | 세이브 스테이트 |
| `sdmc:/pokedaisy/cheats/` | 치트, 게임마다 파일 하나 |
| `sdmc:/pokedaisy/kits/` | 게임 키트: PokeDaisy가 아직 모르는 게임의 `.pdkit` 파일 ([Game kits](https://pokedaisy.com/docs/game-kits/)) |
| `sdmc:/pokedaisy/games/` | 컴패니언이 게임마다 남기는 것: 게임별 설정, 이로치 사냥, 보여 줘도 되는 내용 |
| `sdmc:/pokedaisy/settings.ini` | 설정 |
| `sdmc:/pokedaisy/log.txt` | 지난 실행에서 일어난 일: 버그를 알릴 때 첨부해 주세요 |

## 업데이트하기

새 `pokedaisy.3dsx`를 내려받아 `sdmc:/3ds/`의 예전 파일 위에 덮어써요. 게임, 세이브 데이터, 세이브 스테이트, 설정은 모두 `sdmc:/pokedaisy/`에 있어서 그대로 남아요.

## 문제가 생기면

- **소리가 안 나요:** `sdmc:/3ds/dspfirm.cdc`가 없어요. 4단계를 해 주세요.
- **Homebrew Launcher에 PokeDaisy가 없어요:** 파일이 `sdmc:/3ds/`에 있고 이름이 `.3dsx`로 끝나야 해요.
- **게임이 목록에 없어요:** `sdmc:/pokedaisy/roms/`나 그 안의 폴더에 있어야 하고, 압축한 채로 두면 안 돼요. 서로 다른 폴더에 이름이 같은 파일이 있으면 하나만 나와요.
- **세이브 데이터를 안 읽어요:** 세이브는 게임과 정확히 같은 이름에 끝이 `.sav`여야 해요. 실행할 때마다 세이브가 먼저 `sdmc:/pokedaisy/roms/pokedaisy-backups/`에 복사되니까, 예전 사본이 필요하면 거기 있어요.
- **느려요:** 닌텐도 3DS와 2DS는 New 모델보다 느려요. 라이브러리의 `SETTINGS`에서 `VIEW`를 가장 가벼운 화면인 `SHARP 1.5x`로 두세요. `EXPAND` 화면은 지도를 더 넓게 그려서 기기에 부담이 더 커요. GBA 게임은 `GBA CORE`의 `AUTO`가 이 모델에서 더 빠른 실험적인 코어 `GPSP`를 써요.
- **gpSP로만 할 수 있다고 나와요:** 닌텐도 3DS와 2DS에는 큰 게임이 통째로 들어가지 않아서, PokeDaisy가 플레이하는 동안 SD 카드에서 읽어요. 이건 `GPSP`만 할 수 있어요. 다른 코어는 이 모델에서 16MB까지의 게임만 실행해요. 라이브러리에서 게임을 고르고 `X`를 눌러 `GBA CORE`를 `AUTO`로 바꾸세요. 게임 안에서 한 저장은 그대로 이어져요. 다른 코어로 만든 상태 저장은 SD 카드에 남지만 `GPSP`에서는 불러올 수 없어요.
- **게임이 시작되지 않아요:** 위 화면에 이유와 3DS의 메모리 정보가 나와요. 알려 주실 때 메시지 전체를 찍은 사진이나 `sdmc:/pokedaisy/log.txt`를 함께 보내 주세요.

그래도 안 되면 `sdmc:/pokedaisy/log.txt`를 첨부해서 [알려 주세요](https://pokedaisy.com/ko/feedback/#bug).
