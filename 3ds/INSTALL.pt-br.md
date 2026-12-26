<!-- Made from docs/manual/translations/pt-br/3ds.md by website/scripts/install-guides.mjs: edit that page, not this file. -->

# Instalar em um Nintendo 3DS

*Coloque o app homebrew PokeDaisy em um 3DS passo a passo, adicione seus jogos e saves e ligue o som.*

[English](INSTALL.md) · [日本語](INSTALL.ja.md) · [한국어](INSTALL.ko.md) · [Français](INSTALL.fr.md) · [Deutsch](INSTALL.de.md) · [Italiano](INSTALL.it.md) · [Español](INSTALL.es.md) · **Português (Brasil)** · [Português (Portugal)](INSTALL.pt.md)

Também no site: https://pokedaisy.com/pt-br/docs/3ds/

O PokeDaisy também roda no Nintendo 3DS, como app homebrew: seu jogo roda na tela de cima e o companheiro fica na tela de toque, com sua própria biblioteca de jogos, um editor de saves e trocas entre saves. Esta página leva você de um console com firmware personalizado até o seu primeiro jogo.

> [!NOTE]
> A versão para 3DS é uma prévia inicial. Ela foi feita para o **New Nintendo 3DS, New Nintendo 3DS XL e New Nintendo 2DS XL**. Um Nintendo 3DS, 3DS XL ou 2DS original pode abrir, mas pode ficar lento. Os menus estão em inglês por enquanto.

![A biblioteca do PokeDaisy em um 3DS: o jogo escolhido na tela de cima, a lista de jogos na tela de toque](../docs/manual/shots/3ds-library.png "A biblioteca: em cima o jogo sob o cursor, embaixo os seus jogos")

## O que você precisa

- **Um 3DS com firmware personalizado (Luma3DS) e o Homebrew Launcher.** Se o seu console ainda não tem, siga o [3ds.hacks.guide](https://3ds.hacks.guide/). É o guia da comunidade, atualizado para cada console e versão do sistema, e ele prepara tudo o que esta página precisa. Volte aqui quando terminar.
- **O cartão SD** e um computador que consiga ler (ou um app de FTP no 3DS, se preferir não tirar o cartão).
- **Seus próprios jogos.** O PokeDaisy não vem com nenhum jogo. Use ROMs que você mesmo extraiu de cartuchos que você tem: arquivos `.gba`, `.gb` ou `.gbc`.

## Passo 1: baixe o app

1. No computador, abra a [página de versões do PokeDaisy](https://pokedaisy.com/#download-3ds).
2. Na versão mais nova que tiver um arquivo para 3DS, baixe `pokedaisy.3dsx`.

## Passo 2: copie para o cartão SD

1. Desligue o 3DS e coloque o cartão SD dele no computador.
2. Abra a pasta `3ds` na raiz do cartão. A instalação do firmware personalizado criou essa pasta; se ela não estiver lá, crie.
3. Copie `pokedaisy.3dsx` para dentro dela, para que o cartão tenha `sdmc:/3ds/pokedaisy.3dsx`.

`sdmc:/` é o nome que o 3DS dá à raiz do cartão SD: no seu computador, `sdmc:/3ds/` é só a pasta `3ds` do cartão.

> [!TIP]
> Prefere abrir o PokeDaisy pelo menu HOME? Cada versão também tem `pokedaisy.cia`. Abra o FBI no 3DS (a instalação do firmware personalizado já o instalou), escolha **Remote Install**, depois **Scan QR Code**, e escaneie o código na [página da versão](https://pokedaisy.com/releases/latest#3ds). Ou copie `pokedaisy.cia` para o cartão SD e instale pela lista **SD** do FBI. Os passos abaixo são os mesmos, e você abre o PokeDaisy pelo ícone dele no menu HOME.

## Passo 3: adicione seus jogos e saves

1. Na raiz do cartão, crie uma pasta `pokedaisy` e, dentro dela, uma pasta `roms`: `sdmc:/pokedaisy/roms/`. (O PokeDaisy cria as duas na primeira vez que abre, se preferir abrir uma vez antes.)
2. Copie seus jogos para `roms`. Pode usar subpastas (por exemplo, `roms/gba/`). Descompacte os jogos antes: no 3DS, o PokeDaisy só lê arquivos `.gba`, `.gb` e `.gbc` soltos. Jogos de DS vão em outro lugar: veja a seção sobre jogos de DS mais abaixo.
3. Vai trazer um save de outro emulador? Coloque em `roms` ao lado do jogo, com o mesmo nome e `.sav` no final: `Pokemon Emerald.gba` lê `Pokemon Emerald.sav`. Um save do RetroArch termina em `.srm`: renomeie para `.sav`. Guarde também uma cópia do save no computador, por garantia.

Sem save, o jogo começa do zero e o PokeDaisy cria o `.sav` na mesma pasta na primeira vez que você salvar no jogo.

## Passo 4: ligue o som

O homebrew de 3DS só consegue tocar som depois que o firmware de áudio do console é copiado para o cartão SD. Isso é feito uma vez só:

1. Coloque o cartão SD de volta, ligue o 3DS, segure **L** e então aperte **para baixo** no direcional e **SELECT** para abrir o menu Rosalina.
2. Escolha **Miscellaneous options** e depois **Dump DSP firmware**.
3. Aperte **B** até o menu fechar.

Isso grava `sdmc:/3ds/dspfirm.cdc`. Sem ele, os jogos rodam sem som. Se você já fez isso antes para outro app, não precisa fazer nada.

## Passo 5: abra o PokeDaisy

1. Abra o Homebrew Launcher. Em um console preparado com o 3ds.hacks.guide, ele abre pelo app de jogo por download (Download Play).
2. Escolha **PokeDaisy** na lista.

A biblioteca abre: a tela de toque lista seus jogos e a tela de cima mostra o que está sob o cursor, com seu jogador, tempo de jogo e equipe depois que você jogar. Mova com o direcional ou toque em um jogo, e aperte **A** para jogar.

![O primeiro início da biblioteca, sem jogos: a tela de cima diz para colocar seus jogos em sdmc:/pokedaisy/roms/](../docs/manual/shots/3ds-library-empty.png "Ainda sem jogos: a biblioteca diz onde eles ficam")

Se a biblioteca disser **No games yet**, confira se os jogos estão direto em `sdmc:/pokedaisy/roms/` e terminam em `.gba`, `.gb` ou `.gbc`.

## Como se orientar

| Botão | O que faz |
| --- | --- |
| **A** | Joga o jogo sob o cursor |
| **L** / **R** | Troca as visões da biblioteca: `ALL`, `RECENT`, `GBA`, `GB`, `HACKS`, `DS` |
| **SELECT** | A próxima página: jogos, `SAVE EDITOR`, `TRADE SAVES`, `SETTINGS` |
| **START** | Fecha o PokeDaisy e volta ao Homebrew Launcher |

No jogo, os botões do GBA são os mesmos do 3DS (o botão deslizante funciona como o direcional) e a tela de toque é o companheiro. Mais alguns:

| Botão | O que faz |
| --- | --- |
| **Y** | O menu rápido: PC, `FLY`, sua bicicleta, estados salvos, avanço rápido e mais |
| **X** | No mapa, passa os botões para o companheiro (**X** de novo devolve ao jogo) |
| **ZR** | Avanço rápido enquanto segura (New 3DS) |
| **ZL** | A aba anterior do companheiro (New 3DS) |

Enquanto você avança rápido, ainda ouve o jogo, acelerado: a música toca mais rápida e mais aguda. Para avançar rápido em silêncio, coloque `FF MUSIC` nas `SETTINGS` do companheiro em `OFF`.

Para sair de um jogo, use `CLOSE GAME` no fim das `SETTINGS` do companheiro. O botão **HOME** e fechar o console também funcionam.

Os menus existem em inglês, francês, alemão, italiano, espanhol, português, japonês, coreano e chinês. `LANGUAGE` nas `SETTINGS` da biblioteca (e no fim das do companheiro) escolhe um; `AUTO` segue o idioma do jogo, senão o do seu 3DS.

![A página SETTINGS da biblioteca em um 3DS: VIEW, SORT, THEME, DARK MODE, SCREEN, ASPECT e o som](../docs/manual/shots/3ds-settings.png "As SETTINGS da biblioteca: a aparência e a tela para todos os jogos")

## Ao lado do jogo

A maioria dos tamanhos de `VIEW` deixa um espaço ao lado do jogo. `SETTINGS` > `SIDE BARS` escolhe o que fica ali: `DEFAULT` (branco ao lado de um jogo de Game Boy, preto ao lado de um de GBA), `BLACK`, `WHITE`, `GRAY`, `THEME` (a cor do seu tema), `FLOWERS` (a página da biblioteca) ou `GAME, BLURRED` (a imagem do jogo, desfocada e escurecida).

Para usar esse espaço, coloque `HUD` > `LAYOUT` em `WINGS`: sua equipe, um mapa e os Pokémon selvagens da área, ou os dados da batalha, ficam em volta do jogo. Veja [Wings](https://pokedaisy.com/docs/hud/#wings).

## Quais jogos funcionam

Qualquer jogo de Game Boy, Game Boy Color ou Game Boy Advance roda. O companheiro lê os jogos que o PokeDaisy conhece no Android: FireRed, LeafGreen, Ruby, Sapphire e Emerald, Red, Blue, Yellow, Gold, Silver e Crystal, e muitos hacks de ROM ([Jogos compatíveis](https://pokedaisy.com/docs/supported-games/) tem a lista). Jogos de DS não rodam dentro do PokeDaisy, mas alguns aparecem na biblioteca e abrem por outro app: veja a seção sobre jogos de DS mais abaixo.

## Jogos de DS

Diamond, Pearl, Platinum, HeartGold, SoulSilver, Black, White, Black 2 e White 2 aparecem na biblioteca em `DS`, com uma página própria. A página lê jogos em inglês, francês, alemão, italiano e espanhol; um jogo japonês ou coreano também aparece e `PLAY` abre ele, mas a página dele não consegue ler o save. O PokeDaisy não roda jogos de DS por conta própria: `PLAY` passa o jogo para o TWiLight Menu++, que já precisa estar instalado no seu 3DS, e o jogo abre na hora, sem menu no meio.

1. Instale o TWiLight Menu++, se ainda não tiver. [O guia dele](https://wiki.ds-homebrew.com/twilightmenu/) cobre todos os consoles.
2. Copie o arquivo `.nds` do jogo para `sdmc:/roms/nds/`, a pasta onde o TWiLight Menu++ procura. Ele aparece na biblioteca do PokeDaisy na próxima vez que ela abrir.
3. Selecione o jogo e aperte **A**. A página abre com quatro abas (**SELECT** ou as abas da tela de toque trocam de uma para outra):

| Aba | O que mostra |
| --- | --- |
| `PLAY` | O jogo, seu treinador e um botão `PLAY` que abre o jogo no TWiLight Menu++ |
| `PARTY` | Sua equipe: ícones, níveis, saúde, itens segurados. **A** abre os golpes de um Pokémon |
| `TRAINER` | Seu nome, seu ID, seu dinheiro, seu tempo de jogo e suas insígnias |
| `BOXES` | Todas as caixas do PC. **L** e **R** trocam de caixa, **A** abre um Pokémon |

A página lê o save do jogo do jeito que estava na última vez que você salvou no jogo, então um Pokémon capturado depois não aparece até você salvar. É o save que o TWiLight Menu++ guarda: um `.sav` com o nome do jogo, em uma pasta `saves` ao lado do jogo (ou logo ao lado). O PokeDaisy só lê e nunca muda o save. Nomes, golpes, itens e ícones vêm do seu próprio arquivo do jogo, e o nível de um Pokémon na caixa é calculado pela experiência dele.

Sem save, a página avisa, e `PLAY` ainda abre o jogo. Para abrir o jogo, o PokeDaisy configura o TWiLight Menu++ para abrir esse jogo sozinho e coloca de volta cada configuração que mudou na próxima vez que o PokeDaisy abrir. Antes da primeira mudança, ele guarda uma cópia das configurações do TWiLight Menu++ do jeito que estavam: `settings.ini.pokedaisy-backup`, em `sdmc:/_nds/TWiLightMenu/`. Se o jogo não abrir, a tela de cima diz o motivo, quase sempre que o TWiLight Menu++ não está instalado. Volte ao PokeDaisy do jeito que você abriu, pelo menu HOME ou pelo Homebrew Launcher.

## Onde fica cada coisa no cartão SD

| Caminho | O que tem lá |
| --- | --- |
| `sdmc:/3ds/pokedaisy.3dsx` | O app |
| `sdmc:/3ds/dspfirm.cdc` | O firmware de áudio (passo 4) |
| `sdmc:/pokedaisy/roms/` | Seus jogos, e o `.sav` de cada um ao lado |
| `sdmc:/roms/nds/` | Seus jogos de DS (e os saves deles, em `saves`), para o TWiLight Menu++ |
| `sdmc:/_nds/TWiLightMenu/settings.ini.pokedaisy-backup` | As configurações do TWiLight Menu++ do jeito que estavam antes do primeiro jogo de DS aberto pelo PokeDaisy |
| `sdmc:/pokedaisy/roms/pokedaisy-backups/` | Uma cópia de cada save antes de cada início, os 10 mais novos por jogo |
| `sdmc:/pokedaisy/states/` | Os estados salvos |
| `sdmc:/pokedaisy/cheats/` | Os cheats, um arquivo por jogo |
| `sdmc:/pokedaisy/kits/` | Os kits de jogo: um arquivo `.pdkit` para um jogo que o PokeDaisy ainda não conhece ([Game kits](https://pokedaisy.com/docs/game-kits/)) |
| `sdmc:/pokedaisy/games/` | O que o companheiro guarda de cada jogo: as configurações dele, as caças a shiny e o que ele pode mostrar |
| `sdmc:/pokedaisy/settings.ini` | Suas configurações |
| `sdmc:/pokedaisy/log.txt` | O que o último início fez: anexe quando for relatar um bug |

## Atualizar

Baixe o `pokedaisy.3dsx` novo e copie por cima do antigo em `sdmc:/3ds/`. Seus jogos, saves, estados e configurações ficam todos em `sdmc:/pokedaisy/` e continuam como estão.

## Se algo der errado

- **Sem som:** está faltando `sdmc:/3ds/dspfirm.cdc`. Faça o passo 4.
- **O PokeDaisy não aparece no Homebrew Launcher:** o arquivo precisa estar em `sdmc:/3ds/` e terminar em `.3dsx`.
- **Um jogo não aparece na lista:** ele precisa estar em `sdmc:/pokedaisy/roms/` ou em uma pasta dentro dela, e não compactado. Dois arquivos com o mesmo nome em pastas diferentes aparecem só uma vez.
- **Meu save não carregou:** ele precisa ter exatamente o nome do jogo com `.sav` no final. Todo início copia o save primeiro para `sdmc:/pokedaisy/roms/pokedaisy-backups/`, então uma cópia mais antiga está lá se você precisar.
- **Está lento:** um 3DS ou 2DS original é mais lento que os modelos New. Nas `SETTINGS` da biblioteca, deixe `VIEW` em `SHARP 1.5x`, a visualização mais leve: as visualizações `EXPAND` desenham mais do mapa e exigem mais do console. Em um jogo de GBA, o `GBA CORE` em `AUTO` já usa o `GPSP` nesses modelos, um experimental e mais rápido.
- **Um jogo diz que só funciona com o gpSP:** um 3DS ou 2DS original não tem espaço para um jogo grande inteiro, então o PokeDaisy lê o jogo do cartão SD enquanto você joga. Só o `GPSP` consegue fazer isso. Os outros núcleos abrem ali jogos de até 16 MB. Aperte `X` no jogo na biblioteca e coloque o `GBA CORE` em `AUTO`. O save feito no jogo continua valendo. Os estados salvos com outro núcleo ficam no cartão SD, mas o `GPSP` não consegue carregá-los.
- **O jogo não abriu:** a tela de cima diz o motivo, seguido da memória do seu 3DS. Quando falar com a gente, tire uma foto da mensagem inteira ou anexe o `sdmc:/pokedaisy/log.txt`.

Ainda com problema? [Avise a gente](https://pokedaisy.com/pt-br/feedback/#bug) e anexe `sdmc:/pokedaisy/log.txt`.
