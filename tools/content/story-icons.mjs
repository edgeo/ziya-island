// node tools/content/story-icons.mjs <dependencies directory> <output directory>
import fs from 'node:fs';
import path from 'node:path';
import {createRequire} from 'node:module';

const [deps, output] = process.argv.slice(2);
if (!deps || !output) throw Error('Usage: node story-icons.mjs <deps directory> <output directory>');
const req = createRequire(path.join(path.resolve(deps), 'package.json'));
const {Resvg} = req('@resvg/resvg-js');
const out = path.resolve(output);

const c = {
  ink: '#38594f', green: '#a1cfa8', leaf: '#72ad84', pale: '#e4efdc',
  yellow: '#f4d17c', gold: '#b58b32', blue: '#9bc6df', water: '#78b3d4',
  cream: '#fff3ce', skin: '#efc7a2', hair: '#596356', coral: '#d8947e',
  gray: '#afbeb4', white: '#fffcf2', red: '#dc695f', black: '#3b4248',
};
const tag = (name, attrs, body = '') => `<${name} ${Object.entries(attrs).map(([k, v]) => `${k}="${v}"`).join(' ')}>${body}</${name}>`;
const p = (d, fill = 'none', attrs = {}) => tag('path', {d, fill, ...attrs});
const circle = (cx, cy, r, fill, attrs = {}) => tag('circle', {cx, cy, r, fill, ...attrs});
const ellipse = (cx, cy, rx, ry, fill, attrs = {}) => tag('ellipse', {cx, cy, rx, ry, fill, ...attrs});
const box = (x, y, width, height, fill, rx = 8, attrs = {}) => tag('rect', {x, y, width, height, rx, fill, ...attrs});
const line = (x1, y1, x2, y2, attrs = {}) => tag('line', {x1, y1, x2, y2, ...attrs});
const g = (body, transform = '', attrs = {}) => tag('g', {transform, ...attrs}, Array.isArray(body) ? body.join('') : body);
const at = (body, x, y, scale = 1, angle = 0) => g(body, `translate(${x} ${y}) rotate(${angle}) scale(${scale})`);
const arrow = d => p(d, 'none', {stroke: c.gold, 'stroke-width': 4.5, 'marker-end': 'url(#arrow)'});
const focus = (x, y, rx, ry = rx) => ellipse(x, y, rx, ry, 'none', {stroke: c.gold, 'stroke-width': 3.5, 'stroke-dasharray': '7 5'});
const ground = (x = 120, y = 177, rx = 86) => ellipse(x, y, rx, 8, c.pale, {stroke: 'none'});
const leaf = (x, y, scale = 1, angle = 0) => at([
  p('M0 0 Q-23 -34 0 -55 Q23 -34 0 0Z', c.green),
  p('M0 -3 V-42 M0 -22 L-9 -31 M0 -31 L9 -40'),
], x, y, scale, angle);
const ball = (x, y, r = 24, color = c.blue) => g([
  circle(x, y, r, color),
  p(`M${x - r * .65} ${y - r * .25} Q${x} ${y + r * .3} ${x + r * .65} ${y - r * .25}`, 'none', {stroke: c.white, 'stroke-width': 3}),
  p(`M${x - r * .25} ${y - r * .65} Q${x + r * .3} ${y} ${x - r * .25} ${y + r * .65}`, 'none', {stroke: c.white, 'stroke-width': 3}),
]);
const heart = (x, y, scale = 1) => at(p('M0 22 C-48 -7 -23 -42 0 -19 C23 -42 48 -7 0 22Z', c.coral), x, y, scale);
const person = (x, y, scale = 1, {shirt = c.blue, longHair = false, elder = false, arms} = {}) => at([
  longHair ? p('M-17 -82 Q-18 -109 0 -109 Q22 -108 18 -77 L23 -66 H-21Z', c.hair) : '',
  line(-7, -26, -10, 0, {'stroke-width': 6}), line(7, -26, 10, 0, {'stroke-width': 6}),
  p(arms || 'M-14 -58 L-25 -33 M14 -58 L25 -33', 'none', {stroke: c.skin, 'stroke-width': 8}),
  box(-16, -66, 32, 42, shirt, 10), circle(0, -84, 17, c.skin),
  p('M-16 -88 Q-15 -109 4 -102 Q18 -102 17 -86 L7 -94 Q-3 -86 -16 -88Z', elder ? c.gray : c.hair),
  circle(-6, -83, 1.6, c.ink, {stroke: 'none'}), circle(6, -83, 1.6, c.ink, {stroke: 'none'}),
  p('M-5 -75 Q0 -71 5 -75'),
  elder ? g([circle(-7, -83, 5, 'none'), circle(7, -83, 5, 'none'), line(-2, -83, 2, -83)]) : '',
  line(-15, 1, -5, 1, {'stroke-width': 5}), line(5, 1, 15, 1, {'stroke-width': 5}),
], x, y, scale);
const profile = (x, y, scale = 1) => at([
  p('M-6 -25 L-13 0 M7 -25 L15 0', 'none', {'stroke-width': 6}),
  p('M-12 -58 L-24 -37', 'none', {stroke: c.skin, 'stroke-width': 8}),
  box(-15, -66, 30, 42, c.blue, 10),
  p('M12 -84 C12 -108 -16 -107 -16 -88 L-23 -80 L-16 -77 Q-15 -65 0 -68 Q14 -68 12 -84Z', c.skin),
  p('M-16 -91 Q-11 -109 5 -101 Q17 -99 13 -78 L4 -82 L3 -94Z', c.hair),
  circle(-12, -85, 1.5, c.ink, {stroke: 'none'}),
], x, y, scale);
const book = (x, y, scale = 1, writing = false) => at([
  p('M0 -24 Q-31 -43 -58 -28 V31 Q-27 18 0 38 Q27 18 58 31 V-28 Q31 -43 0 -24Z', c.cream),
  p('M0 -24 V37'),
  writing ? g([
    // Previously learned sun/moon strokes; no font or target-character text.
    p('M-40 -13 H-19 V15 H-40Z M-40 1 H-19'),
    p('M21 18 Q27 7 26 -15 H45 V18 M27 -4 H44 M27 6 H44'),
  ], '', {'stroke-width': 3.5}) : g([
    p('M-45 -11 Q-30 -16 -13 -7 M-45 1 Q-30 -4 -13 5 M13 -7 Q30 -16 45 -11 M13 5 Q30 -4 45 1'),
  ], '', {stroke: c.gray, 'stroke-width': 2.5}),
], x, y, scale);
const tree = (x, y, scale = 1) => at([
  box(-9, -67, 18, 67, c.skin, 4),
  circle(-22, -77, 29, c.green), circle(23, -78, 29, c.green), circle(0, -104, 35, c.green),
  p('M0 -30 V-74 M0 -47 L-17 -61 M0 -61 L17 -76'),
], x, y, scale);
const sprout = (x, y, scale = 1) => at([
  p('M0 0 V-44'), leaf(0, -19, .65, -55), leaf(0, -30, .65, 55),
], x, y, scale);
const house = (x, y, scale = 1, open = false) => at([
  box(-62, -83, 124, 83, c.cream, 4),
  p('M-75 -81 L0 -143 L75 -81Z', c.green),
  box(-19, -60, 38, 60, open ? c.hair : c.yellow, 3),
  open ? p('M-19 -60 L4 -49 V10 L-19 0Z', c.yellow) : circle(10, -28, 2, c.ink),
  box(-49, -60, 19, 23, c.blue, 3), box(30, -60, 19, 23, c.blue, 3),
], x, y, scale);
const sun = (x, y, r = 22) => g([
  ...Array.from({length: 8}, (_, i) => at(line(0, -r - 7, 0, -r - 13, {stroke: c.gold}), x, y, 1, i * 45)),
  circle(x, y, r, c.yellow),
]);
const sizeScene = small => g([
  ground(), ball(77, 114, 41), ball(177, 136, 20),
  focus(small ? 177 : 77, small ? 136 : 114, small ? 30 : 51),
  arrow(small ? 'M177 39 V90' : 'M77 24 V48'),
]);
const verticalScene = down => g([
  box(73, 90, 94, 8, c.skin, 3), box(73, 159, 94, 8, c.skin, 3),
  ball(120, 65, 21), ball(120, 134, 21),
  focus(120, down ? 134 : 65, 31), arrow(down ? 'M38 62 V134 H76' : 'M38 137 V65 H76'),
]);
const horizontalScene = right => g([
  ground(), line(120, 44, 120, 159, {stroke: c.gray, 'stroke-dasharray': '5 7'}),
  ball(61, 114, 25), ball(179, 114, 25), focus(right ? 179 : 61, 114, 37),
  arrow(right ? 'M128 32 Q179 32 179 61' : 'M112 32 Q61 32 61 61'),
]);
const queueScene = back => g([
  ground(), profile(51, 175, .8), profile(120, 175, .8), profile(189, 175, .8),
  arrow('M204 36 H36'), focus(back ? 189 : 51, 132, 29, 53),
]);
const countScene = few => g([
  box(18, 46, 98, 121, c.pale, 14, {stroke: 'none'}), box(125, 46, 98, 121, c.pale, 14, {stroke: 'none'}),
  ...[0, 1, 2].flatMap(row => [0, 1, 2].map(col => ball(41 + col * 26, 77 + row * 29, 9))),
  ball(155, 109, 10), ball(193, 109, 10), focus(few ? 174 : 67, 106, 51, 65),
  arrow(few ? 'M174 12 V30' : 'M67 12 V30'),
]);
const pronounScene = target => {
  const x = [52, 120, 188][target === 'me' ? 0 : target === 'you' ? 1 : 2];
  return g([
    ground(), focus(x, 131, 29, 52),
    person(52, 179, .82), person(120, 179, .82, {shirt: c.yellow}),
    person(188, 179, .82, {shirt: c.green, longHair: target === 'she'}),
    p('M20 19 H72 Q80 19 80 27 V45 Q80 53 72 53 H54 L46 68 V53 H20 Q12 53 12 45 V27 Q12 19 20 19Z', c.white),
    p('M26 32 Q34 25 42 32 M50 39 Q58 46 66 39', 'none', {stroke: c.gray}),
    arrow(target === 'me' ? 'M77 107 Q95 133 56 129' : target === 'you' ? 'M73 112 Q94 85 118 119' : 'M73 113 Q123 64 187 119'),
  ]);
};
const travelScene = away => g([
  ground(), person(49, 175, .95, {shirt: c.yellow}), person(160, 174, .73),
  circle(49, 187, 5, c.gold, {stroke: 'none'}),
  arrow(away ? 'M82 74 Q132 35 207 74' : 'M208 74 Q137 35 83 74'),
  p('M86 180 Q125 188 177 179', 'none', {stroke: c.gray, 'stroke-dasharray': '4 7'}),
]);
const boundaryScene = enter => g([
  ground(), house(156, 164, .88, true), person(38, 177, .7),
  arrow(enter ? 'M75 139 H164' : 'M168 139 H77'),
]);
const doorScene = closed => g([
  ground(), box(68, 25, 104, 146, c.cream, 6), box(80, 36, 80, 135, c.hair, 2),
  closed ? g([box(83, 39, 74, 129, c.yellow, 2), circle(144, 105, 4, c.gold)])
    : g([p('M83 39 L123 57 V183 L83 168Z', c.yellow), circle(113, 112, 3, c.gold), sun(145, 79, 9)]),
  arrow(closed ? 'M207 99 Q211 48 179 43' : 'M37 74 Q26 118 57 136'),
]);

const scenes = {
  'word-wind': () => g([
    p('M25 72 H140 C176 72 177 29 150 33 C133 35 133 50 142 54 M20 102 H190 C219 102 220 65 199 69 M41 131 H139 C175 131 177 169 150 168'),
    leaf(72, 160, .5, -62), leaf(192, 146, .48, 65),
  ], '', {'stroke-width': 4}),
  'word-flower': () => g([
    ground(), p('M120 173 V90'), leaf(119, 146, .65, -62), leaf(120, 158, .6, 59),
    ...Array.from({length: 6}, (_, i) => at(ellipse(0, -23, 15, 25, i % 2 ? c.cream : c.yellow), 120, 77, 1, i * 60)),
    circle(120, 77, 18, c.coral),
  ]),
  'word-grass': () => g([
    ground(), ...[[-57, .8], [-20, 1.12], [22, .92], [59, .7]].map(([x, scale]) => at(
      p('M-29 0 Q-27 -26 -43 -50 Q-15 -38 -10 -14 Q-15 -54 1 -83 Q17 -53 12 -18 Q24 -48 43 -56 Q28 -25 30 0Z', c.green),
      120 + x, 173, scale)),
  ]),
  'word-leaf': () => g([ground(), leaf(115, 174, 2.4, 18)]),
  'word-grove': () => g([ground(), tree(66, 170, .74), tree(175, 170, .74), tree(121, 181, 1)]),
  'word-river': () => g([
    p('M20 50 Q76 22 120 49 Q166 78 220 47 V172 Q168 190 123 168 Q69 146 20 177Z', c.pale, {stroke: 'none'}),
    p('M87 25 C39 78 179 77 141 116 S59 152 96 182 H164 C125 155 216 130 181 97 S91 65 134 25Z', c.blue),
    p('M101 46 Q93 53 103 59 M144 93 Q163 98 160 108 M122 140 Q106 149 123 157', 'none', {stroke: c.white}),
    leaf(46, 134, .45, -25), leaf(208, 168, .4, 25),
  ]),
  'word-sea': () => g([
    sun(178, 48, 18), p('M19 91 Q40 75 61 91 T103 91 T145 91 T187 91 T221 91 V176 H19Z', c.blue),
    ...[113, 140, 162].map((y, i) => p(`M${35 + i * 5} ${y} q13 -12 26 0 t26 0 m30 0 q13 -12 26 0 t26 0`, 'none', {stroke: c.white})),
  ]),
  'word-stone': () => g([
    ground(), p('M54 153 L39 126 L68 92 L112 99 L129 139 L111 164Z', c.gray),
    p('M109 164 L104 121 L133 57 L178 68 L203 121 L185 165Z', '#c6d0c1'),
    p('M133 57 L145 110 L104 121 M145 110 L203 121', 'none', {stroke: '#91a397'}),
    ellipse(58, 170, 23, 10, c.gray),
  ]),
  'word-field': () => g([
    p('M49 60 L195 48 L220 156 L21 176Z', c.skin),
    ...[0, 1, 2].map(i => p(`M${49 - i * 7} ${80 + i * 33} L${198 + i * 7} ${68 + i * 34}`, 'none', {stroke: c.cream, 'stroke-width': 5})),
    ...[0, 1, 2].flatMap(row => [0, 1, 2, 3].map(col => sprout(61 + col * 40 - row * 3, 80 + row * 33 - col * 3, .3))),
  ]),
  'word-bamboo': () => g([
    ground(), ...[[68, 33], [119, 22], [169, 53]].map(([x, top]) => g([
      box(x - 7, top, 14, 173 - top, c.green, 6),
      ...[top + 31, top + 65, top + 99].filter(y => y < 167).map(y => line(x - 9, y, x + 9, y)),
      leaf(x, top + 64, .7, -65), leaf(x, top + 92, .65, 65),
    ])),
  ]),
  'word-big': () => sizeScene(false),
  'word-small': () => sizeScene(true),
  'word-up': () => verticalScene(false),
  'word-down': () => verticalScene(true),
  'word-left': () => horizontalScene(false),
  'word-right': () => horizontalScene(true),
  'word-front': () => queueScene(false),
  'word-back': () => queueScene(true),
  'word-many': () => countScene(false),
  'word-few': () => countScene(true),
  'word-me': () => pronounScene('me'),
  'word-you': () => pronounScene('you'),
  'word-he': () => pronounScene('he'),
  'word-she': () => pronounScene('she'),
  'word-child': () => g([
    ground(), person(121, 177, .9, {shirt: c.yellow, arms: 'M-14 -58 L-38 -76 M14 -58 L38 -76'}),
    ball(188, 157, 19), p('M78 42 L80 30 M88 49 L99 45', 'none', {stroke: c.gold}),
  ]),
  'word-female': () => g([
    ground(), person(120, 178, 1.35, {shirt: c.green, longHair: true}),
  ]),
  'word-elder': () => g([
    ground(), person(109, 177, 1.24, {shirt: c.green, elder: true}),
    p('M145 139 V123 Q145 113 154 113 Q162 113 162 122 V180', 'none', {stroke: c.hair, 'stroke-width': 5}),
  ]),
  'word-teacher': () => g([
    ground(), line(54, 131, 45, 177), line(151, 131, 161, 177),
    box(25, 27, 144, 105, c.skin, 6), box(33, 35, 128, 89, '#5d8770', 3),
    circle(67, 72, 16, c.yellow), p('M103 54 L128 91 H96Z', c.blue),
    person(189, 178, 1.05, {shirt: c.yellow, arms: 'M-14 -58 L-40 -81 M14 -58 L25 -33'}),
    line(145, 95, 112, 70, {stroke: c.cream, 'stroke-width': 4}),
  ]),
  'word-home': () => g([
    ground(), house(120, 174, 1.03),
    person(82, 175, .57, {shirt: c.blue}), person(158, 175, .57, {shirt: c.green, longHair: true}),
    person(120, 183, .42, {shirt: c.yellow}), heart(120, 61, .25),
  ]),
  'word-friend': () => g([
    ground(), person(77, 177, 1.1, {shirt: c.blue, arms: 'M-14 -58 L-25 -33 M14 -58 L39 -37'}),
    person(163, 177, 1.1, {shirt: c.green, arms: 'M-14 -58 L-39 -37 M14 -58 L25 -33'}),
    heart(120, 46, .52),
  ]),
  'word-come': () => travelScene(false),
  'word-go': () => travelScene(true),
  'word-exit': () => boundaryScene(false),
  'word-enter': () => boundaryScene(true),
  'word-open': () => doorScene(false),
  'word-close': () => doorScene(true),
  'word-eat': () => g([
    person(105, 157, 1.1, {shirt: c.yellow}),
    box(28, 148, 184, 13, c.skin, 4), line(45, 162, 43, 184), line(195, 162, 197, 184),
    p('M142 128 H201 Q199 152 172 152 Q146 152 142 128Z', c.blue),
    ellipse(171, 128, 30, 6, c.cream),
    p('M136 108 L121 83', 'none', {stroke: c.skin, 'stroke-width': 8}),
    line(133, 100, 117, 83, {stroke: c.gray, 'stroke-width': 4}), ellipse(113, 80, 7, 4, c.cream),
  ]),
  'word-drink': () => g([
    ground(), person(104, 179, 1.3, {shirt: c.green, arms: 'M-14 -58 L-25 -33 M14 -58 L34 -75'}),
    at(g([p('M-12 -16 H12 L9 15 H-9Z', c.blue), p('M12 -10 Q27 -9 23 4 Q21 10 11 8')]), 141, 86, 1, -23),
    p('M188 42 C188 42 173 60 173 66 A15 15 0 0 0 203 66 C203 60 188 42 188 42Z', c.blue),
  ]),
  'word-learn': () => g([
    ground(), person(120, 177, 1.25, {shirt: c.blue}), book(120, 130, 1.04),
    sun(190, 43, 12),
  ]),
  'word-love': () => g([
    heart(120, 104, 2.25), p('M70 75 Q72 59 90 58', 'none', {stroke: c.white, 'stroke-width': 5}),
  ]),
  'word-morning': () => g([
    sun(120, 116, 39), p('M21 143 Q67 105 111 141 Q156 106 219 143 V169 H21Z', c.green),
    line(24, 171, 216, 171), arrow('M202 104 V57'),
    p('M45 60 Q52 52 59 60 Q66 52 73 60', 'none', {stroke: c.gray}),
  ]),
  'word-evening': () => g([
    p('M151 31 A61 61 0 1 0 183 131 A58 58 0 0 1 151 31Z', c.yellow),
    ...[[49, 40], [195, 51], [204, 107], [48, 114]].map(([x, y]) => at(p('M0 -8 L3 -3 L8 0 L3 3 L0 8 L-3 3 L-8 0 L-3 -3Z', c.cream), x, y)),
    p('M30 175 Q76 144 115 167 Q165 138 212 175Z', c.green),
  ]),
  'word-white': () => g([
    ground(), ball(120, 106, 57, c.white),
    p('M88 72 Q98 61 108 62', 'none', {stroke: c.gray}),
  ]),
  'word-red': () => g([ground(), ball(120, 106, 57, c.red)]),
  'word-black': () => g([ground(), ball(120, 106, 57, c.black)]),
  'word-good': () => g([
    ground(), p('M82 153 V98 L107 75 L114 39 Q116 25 128 32 Q137 37 132 58 L128 82 H169 Q187 82 184 100 L174 146 Q171 161 155 161 H104Z', c.skin),
    box(51, 99, 34, 64, c.blue, 7),
    p('M160 49 L169 57 L188 36', 'none', {stroke: c.leaf, 'stroke-width': 6}),
  ]),
  'word-grow': () => g([
    ground(), ellipse(120, 167, 64, 15, c.skin), sprout(120, 163, 1.65),
    p('M109 170 Q120 180 131 170', 'none', {stroke: c.hair}), arrow('M192 139 V74'),
    sun(53, 45, 17),
  ]),
  'word-character': () => g([ground(), book(120, 111, 1.6, true)]),
  'word-bag': () => g([
    ground(), p('M91 60 V45 Q91 22 120 22 Q149 22 149 45 V60', 'none', {'stroke-width': 8}),
    box(57, 55, 126, 116, c.green, 23), p('M58 87 Q120 108 182 87'),
    box(77, 113, 86, 42, c.cream, 10), circle(120, 91, 5, c.gold),
    line(88, 128, 152, 128),
  ]),
  'word-ball': () => g([ground(), ball(120, 105, 63)]),
};

fs.mkdirSync(out, {recursive: true});
for (const [name, draw] of Object.entries(scenes)) {
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="720" height="600" viewBox="0 0 240 200">
    <defs><marker id="arrow" viewBox="0 0 12 12" refX="10" refY="6" markerWidth="12" markerHeight="12" markerUnits="userSpaceOnUse" orient="auto"><path d="M1 1 L10 6 L1 11" fill="none" stroke="${c.gold}" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/></marker></defs>
    <g fill="none" stroke="${c.ink}" stroke-width="2.8" stroke-linecap="round" stroke-linejoin="round">${draw()}</g>
  </svg>`;
  const png = new Resvg(svg, {font: {loadSystemFonts: false}}).render().asPng();
  fs.writeFileSync(path.join(out, `${name}.png`), png);
}
console.log(`Generated ${Object.keys(scenes).length} transparent 720x600 PNGs in ${out}`);
