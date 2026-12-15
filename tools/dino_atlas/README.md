# 小霸王龙精灵图集

游戏里的小恐龙是一张图集（`android/app/src/main/res/drawable-nodpi/dino_sprites.webp`，28 帧）加一张帧表
（`gfx/DinoAtlas.java`，生成文件，别手改）。`gfx/DinoAnim.java` 按物理状态选帧，`gfx/DinoSprite.java` 负责画。

## 重新生成

六张 Gemini 精灵表（纯深蓝底 JPEG，帧按从左到右、从上到下编号）：

| 参数 | 内容 | 用到的帧 |
|---|---|---|
| `--jump` | 12 帧跳跃循环 | 全部 12 帧（蓄力 / 起跳 / 上升 / 最高点 / 下落 / 落地压扁） |
| `--idle` | 站立待机 | 只用第 1 帧量站姿尺寸 |
| `--scared` | 受惊吓跑 | 1～5 |
| `--wave` | 挥手 + 开心奔跑 | 1～4（挥手）、5 / 6 / 8（奔跑） |
| `--turn` | 转头看镜头 + 嗷呜 | 1～3（最高点亮相） |
| `--land` | 落地回弹 | 第 3 帧（最大压扁） |

```
pip install opencv-python-headless numpy pillow
python3 tools/dino_atlas/build_atlas.py --jump a.jpeg --idle b.jpeg --scared c.jpeg --wave d.jpeg --turn e.jpeg --land f.jpeg
```

脚本会：按背景色抠出透明帧（碰到图片边缘的帧补一圈棕描边）、按各表恐龙的面积统一缩放、
算每帧的原点（肚皮正中 + 脚底，腾空的帧脚底抬起）和主角座位（头后缘再往后一点的背脊上），
打包成图集，写出帧表。换帧 / 加帧改脚本里的 `FRAMES` 和 `DinoAnim.java` 的选帧规则即可。
