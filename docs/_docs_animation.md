# 动画效果
Mahiru大约 5 分钟

此页内容

- 为背景或立绘设置动画

- 自定义动画

- 
- 创建动画

- 省略部分属性

- 使用变换

- 设置进出场效果

- 图片立绘嘴型同步

- 
- 准备差分图片

- 最小示例

- 位置立绘示例

- 限制

# # 动画效果

## # 为背景或立绘设置动画
使用语句 setAnimation:动画名 -target=作用目标;
示例：

```
; // 为中间立绘设置一个从下方进入的动画，并转到下一句
setAnimation:enter-from-bottom -target=fig-center -next;

```

目前，预制的动画有：
动画效果动画名持续时间（毫秒）
渐入enter300
渐出exit300
左右摇晃一次shake1000
从下侧进入enter-from-bottom500
从左侧进入enter-from-left500
从右侧进入enter-from-right500
前后移动一次move-front-and-back1000
模糊进入blur300
老电影滤镜oldFilm0
点状滤镜dotFilm0
反射滤镜reflectionFilm0
故障滤镜glitchFilm0
RGB 分离滤镜rgbFilm0
光辉滤镜godrayFilm0
移除电影类滤镜removeFilm0
冲击波入场shockwaveIn2000
冲击波退场shockwaveOut2000
这些名称来自 game/animation/animationTable.json。持续时间为 0 的预设通常用于立刻设置或清除滤镜状态。
目前，动画的作用目标有：
target实际目标
fig-left左立绘
fig-center中间立绘
fig-right右侧立绘
bg-main背景
id某个有id的立绘

## # 自定义动画

### # 创建动画
动画文件在 game/animation，你可以创建自己的自定义动画。
动画文件使用 JSON 描述，你可以在 参考文档open in new window 参考JSON语法。
每一个动画文件都代表一个动画序列，使用一个 JSON 数组来描述。下面是一个示例，描述了一个从左侧进入的动画：
示例: enter-from-left.json

```
[
  {
    "alpha": 0,
    "scale": {
      "x": 1,
      "y": 1
    },
    "position": {
      "x": -50,
      "y": 0
    },
    "rotation": 0,
    "blur": 5,
    "duration": 0
  },
  {
    "alpha": 1,
    "scale": {
      "x": 1,
      "y": 1
    },
    "position": {
      "x": 0,
      "y": 0
    },
    "rotation": 0,
    "blur": 0,
    "duration": 500
  }
]

```

其中各个属性代表的释义为：
属性名释义
alpha透明度，范围0-1
scale缩放
position位置偏移
rotation旋转角度，单位为弧度
blur高斯模糊半径
brightness调节亮度
contrast调节对比度
saturation调节饱和度
gamma调节伽马值
colorRed颜色分量:红色, 范围0-255
colorGreen颜色分量:绿色, 范围0-255
colorBlue颜色分量:蓝色, 范围0-255
duration这个时间片的持续时间，单位为毫秒(ms)
oldFilm老电影效果，0代表关闭，1代表开启
dotFilm点状电影效果，0代表关闭，1代表开启
reflectionFilm反射电影效果，0代表关闭，1代表开启
glitchFilm故障电影效果，0代表关闭，1代表开启
rgbFilmRGB电影效果，0代表关闭，1代表开启
godrayFilm光辉效果，0代表关闭，1代表开启
然后，你需要在 animationTable中加上你的自定义动画的文件名（不需要后缀名）
在文件 animationTable.json：

```
["enter-from-left","enter-from-bottom","enter-from-right"]

```

然后，你就可以在脚本中调用：

```
setAnimation:enter-from-left -target=fig-left -next;

```

### # 省略部分属性
如果你的动画只需要操作部分属性，你可以将其他不参与动画的属性留空，使它们保持默认。
示例：enter.json

```
[
  {
    "alpha": 0,
    "duration": 0
  },
  {
    "alpha": 1,
    "duration": 300
  }
]

```

### # 使用变换
一个持续时间为0毫秒，且只有一个时间片的动画就是变换。
示例：

```
[
  {
    "alpha": 0,
    "duration": 0
  }
]

```

## # 设置进出场效果
你还可以覆盖 WebGAL 默认的渐变进出场效果，替换为自己的动画效果，例如：

```
setTransition: -target=fig-center -enter=enter-from-bottom -exit=exit;

```

注意：只有当立绘或背景被设置后，你才能为其设置进出场效果。设置进出场效果的代码写在立绘或背景的设置代码后。并且，设置进出场效果的语句必须紧随设置立绘或背景的语句连续执行，否则无法被正确应用。
提示
为什么要这样做？
在设置立绘或背景时，会为立绘或背景默认设置一个进出场动画。在设置了立绘或背景后，立绘和背景不会立即展示在舞台上，而是会等待进出场效果的设置。
如果在立绘或背景设置后，立即执行设置进出场效果的语句，就可以覆盖掉默认的进出场动画，进而实现进出场效果的自定义。如果没有设置，则在进出场时执行默认动画。
如果不在立绘或背景设置后立即执行进出场效果的设置，等到图像已经进场了，再覆盖进场动画就没有意义了。但如果此时图像还没有出场，设置的出场动画仍有意义。其会在立绘或背景出场时正确地被应用。

## # 图片立绘嘴型同步
WebGAL 支持通过差分图片实现图片立绘的嘴型同步动画。

### # 准备差分图片
为角色准备以下差分立绘：

- 默认图（通常为闭嘴状态）

- 张嘴差分

- 半张嘴差分

- 闭嘴差分（可与默认图相同）

- 可选：睁眼差分、闭眼差分

### # 最小示例
1. 注册差分并上场立绘

```
changeFigure:1/normal.png -id=charA -mouthOpen=1/mouth_open.png -mouthHalfOpen=1/mouth_half.png -mouthClose=1/normal.png;

```

2. 播放语音并驱动嘴型

```
; 通过 id 驱动自由立绘
角色A:你好，世界！ -vocal=charA_hello.wav -figureId=charA;

```

引擎会根据语音的实时音量，在 mouthOpen、mouthHalfOpen、mouthClose 三个差分之间切换，模拟嘴型动画。

### # 位置立绘示例

```
; 上场中间立绘并注册差分
changeFigure:1/normal.png -mouthOpen=1/mouth_open.png -mouthHalfOpen=1/mouth_half.png -mouthClose=1/normal.png;

; 驱动中间立绘嘴型
角色A:你好，世界！ -vocal=charA_hello.wav -center;

```

### # 限制

- 使用 vocal 时，引擎会根据语音音量驱动嘴型；未提供 vocal 但指定了 figureId、left、right 或 center 时，引擎会用模拟音量驱动目标立绘的嘴型差分。

- 此功能仅适用于图片立绘。Live2D 立绘有独立的嘴型参数体系，不使用此差分方式。

- 眨眼差分（eyesOpen、eyesClose）可选，注册后引擎会自动触发随机眨眼动画。

在 GitHub 上编辑此页open in new window
上次编辑于: 
贡献者: Mahiru

上一页
变量
下一页
特效