# 素材与依赖

- 学习伙伴“小芽兔”：本项目使用内置图像生成工具创作。提示：抱薄荷绿书本的圆润白兔、胡萝卜书签、儿童绘本质感、象牙白与鼠尾草绿、透明背景、无文字。实际游戏素材位于 `public/assets/reading-bunny.png`。
- 图标：Lucide，ISC License，通过 `lucide-react` 随应用打包。
- 汉字拼音校验：pinyin-pro，MIT License，本地打包。
- 笔顺演示及描写识别：[Hanzi Writer](https://github.com/chanind/hanzi-writer)，MIT License。
- 汉字小故事：本项目原创 SVG 场景、线条示意及动画；部分场景使用上述 Lucide 图标。象形含义参考香港中文大学[漢語多功能字庫·日](https://humanum.arts.cuhk.edu.hk/Lexis/lexi-mf/search.php?word=%E6%97%A5)、[月](https://humanum.arts.cuhk.edu.hk/Lexis/lexi-mf/search.php?word=%E6%9C%88)、[山](https://humanum.arts.cuhk.edu.hk/Lexis/lexi-mf/search.php?word=%E5%B1%B1)、[水](https://humanum.arts.cuhk.edu.hk/Lexis/lexi-mf/search.php?word=%E6%B0%B4)、[火](https://humanum.arts.cuhk.edu.hk/Lexis/lexi-mf/search.php?word=%E7%81%AB)、[木](https://humanum.arts.cuhk.edu.hk/Lexis/lexi-mf/search.php?word=%E6%9C%A8)。未复制资料中的古文字图片；游戏图形是启蒙示意，不是历史字形复刻。其他字的部件拼合、数量与词语联想只用于学习记忆，不声称为字源。
- 汉字笔画与笔顺：[hanzi-writer-data](https://github.com/chanind/hanzi-writer-data) 2.0.1，数据源于 Make Me a Hanzi，字形来自文鼎科技；遵循 Arphic Public License。数据按原样复制，完整许可随游戏保存在 `public/strokes/ARPHICPL.TXT`，构建产物中同样保留。笔顺内容没有使用洪恩识字的专有素材。
- 界面：React，MIT License；构建：Vite，MIT License。
- 朗读：运行设备提供的中文系统语音；鼓励音效由 Web Audio 本地合成。
