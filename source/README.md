# Source code of NeuroPet 2026.12.29-2

This is the complete source code of `Neurolings.jar` in NeuroPet 2026.12.29-2. The program is under [GPL-3.0](https://github.com/Weiwei1129/NeuroPet/blob/main/LICENSE); there is no warranty.

這裡是 NeuroPet 2026.12.29-2 主程式 `Neurolings.jar` 的完整原始碼，整體以 [GPL-3.0](https://github.com/Weiwei1129/NeuroPet/blob/main/LICENSE) 授權，不提供任何擔保。

## Build / 編譯

You need a JDK 8. Run `build.bat` (Windows) or `sh build.sh`. It makes `Neurolings.jar`; put that in the NeuroPet folder in place of the old one.

需要 JDK 8。執行 `build.bat`（Windows）或 `sh build.sh`，會做出 `Neurolings.jar`，放進 NeuroPet 資料夾取代原本的就可以執行。

## What is in here / 內容

| Folder | What | Licence |
|---|---|---|
| `src` | The code written or changed for this project / 本專案新增和改寫的程式碼 | GPL-3.0 |
| `resources` | Lines, translations and tables that go into the jar / 放進 jar 的台詞、翻譯和資料表 | GPL-3.0 |
| `engine` | The engine as it was before our changes / 沒有改過的引擎：[Shimeji-Desktop](https://github.com/DalekCraft2/Shimeji-Desktop/tree/2fdfa8e60854afb11ff1b511fed838c8c7d6bd95), commit `2fdfa8e` (18 November 2023), DalekCraft2, from Shimeji-ee by Kilkakon and the Shimeji-ee Group, from Shimeji by Yuki Yamada / Group Finity | [licence.txt](engine/licence.txt), [originallicence.txt](engine/originallicence.txt) |
| `engine/src/hqx` | hqx-java | LGPL-3.0 or later, see the files |
| `lib` | JNA (Apache-2.0 or LGPL-2.1), AbsoluteLayout (CDDL / GPLv2+CPE), NimROD Look and Feel (LGPL); not changed / 沒有改過 | their own |
| `package` | `Start.bat` and the voice server, as they are in the package / 安裝包裡的啟動檔和語音程式 | GPL-3.0 |

`resources/heads.tsv`, `neuro_who.bin` and `neuro_singing.txt` are tables of numbers measured from the pictures and the songs. The pictures, the songs, the voice and the models are not part of the program and are not under the GPL: see [授權與來源](https://github.com/Weiwei1129/NeuroPet/blob/main/授權與來源.md).

## What we changed / 我們改了什麼

These files of the engine were changed for NeuroPet in December 2026. The originals are in `engine`, the changed ones in `src`; everything else in `src` is new. 下面這些引擎檔案在 2026 年 12 月改過，原本的在 `engine`，改過的在 `src`；`src` 其他的檔案都是新寫的。

- `com/group_finity/mascot/Main.java`
- `com/group_finity/mascot/Mascot.java`
- `com/group_finity/mascot/action/ActionBase.java`
- `com/group_finity/mascot/action/Breed.java`
- `com/group_finity/mascot/action/Fall.java`
- `com/group_finity/mascot/action/Offset.java`
- `com/group_finity/mascot/action/ScanMove.java`
- `com/group_finity/mascot/behavior/UserBehavior.java`
- `com/group_finity/mascot/config/Configuration.java`
- `com/group_finity/mascot/environment/MascotEnvironment.java`
- `com/group_finity/mascot/image/ImagePair.java`
- `com/group_finity/mascot/image/ImagePairLoader.java`
- `com/group_finity/mascot/imagesetchooser/ImageSetChooser.java`
- `com/group_finity/mascot/win/WindowsTranslucentWindow.java`

`NeuroExtras.java` uses the activity presets of [web-mascot](https://github.com/CommentOut64/web-mascot) (CommentOut64, GPL-3.0-or-later), which builds on [NeurolingsCE-Qt](https://github.com/qingchenyouforcc/NeurolingsCE-Qt) (qingchenyouforcc), [Shijima-Qt](https://github.com/pixelomer/Shijima-Qt) and [libshijima](https://github.com/pixelomer/libshijima) (pixelomer).

## Other versions / 其他版本

Every full and lite package on the [Releases](https://github.com/Weiwei1129/NeuroPet/releases) page has the source of its own version in its `source` folder; the engine in `engine` is the same for all of them. 每個版本的完整版和輕量版裡，`source` 資料夾都有那一版自己的程式碼；引擎每一版都是這裡的 `engine`。
