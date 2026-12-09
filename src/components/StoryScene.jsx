import {
  Apple, Armchair, Baby, Bird, CarFront, Cat, Cloud, CloudRain,
  CupSoda, Dog, DoorOpen, Fish, Heart, Lamp, Rabbit, Shirt,
  Smile, UserRound, Users, Utensils, Wheat,
} from 'lucide-react'
import storyScenes from '../data/story-scenes.json'

export const STORY_SCENES = storyScenes

const green = '#285743'
const peach = '#F1B68F'
const gold = '#EBC36B'
const cream = '#FFF3D9'
const leaf = '#98B69A'

function IconScene({ icon: Icon, fill = peach }) {
  return (
    <g>
      <circle cx="120" cy="94" r="72" fill={cream} stroke="none" />
      <ellipse cx="120" cy="171" rx="64" ry="7" fill={gold} stroke="none" opacity=".45" />
      <Icon x="60" y="35" width="120" height="120" strokeWidth="1.5" fill={fill} />
    </g>
  )
}

function EarDrawing() {
  return (
    <g>
      <path d="M139 161c-7 16-29 19-39 3-6-10-3-22-9-31-9-13-20-27-20-47 0-30 20-51 48-51 29 0 49 21 49 49 0 23-12 36-23 47-8 8-2 21-6 30Z" fill={peach} />
      <path d="M96 90c-1-19 9-33 25-33s27 13 26 29c-1 18-13 20-20 30-5 7-4 15-1 20M106 89c11-9 24-1 19 11-3 8-15 7-18 15" />
    </g>
  )
}

function BookDrawing() {
  return (
    <g>
      <path d="M32 52c30-9 59-6 88 10v108c-27-16-57-19-88-10ZM208 52c-30-9-59-6-88 10v108c27-16 57-19 88-10Z" fill={cream} />
      <path d="M33 147c33-7 61-4 87 12 27-16 55-19 87-12v13c-31-9-61-6-87 10-26-16-56-19-87-10Z" fill={gold} />
      <path d="m49 77 49 9m-49 15 49 9m-49 15 34 6m59-45 49-9m-49 33 49-9m-49 33 34-6" stroke={leaf} />
    </g>
  )
}

function PersonDrawing({ running = false, sitting = false }) {
  return (
    <g>
      <circle cx={running ? 129 : 119} cy="47" r="18" fill={gold} />
      {running ? (
        <>
          <path d="m124 72-19 44 35 14 20 32m-54-46-24 31-29 2m63-56-25-8-20 19m45-30 24 22 25-17" strokeWidth="11" />
          <path d="M43 67h36M32 85h29M39 113h20" stroke={gold} strokeWidth="5" />
        </>
      ) : sitting ? (
        <>
          <path d="M91 85v48h58v39M89 134v38" stroke={leaf} strokeWidth="9" />
          <path d="M117 76v46h42v39h17M117 88l29 17h27" strokeWidth="10" />
          <path d="M102 74h28v43h-28Z" fill={peach} stroke="none" />
        </>
      ) : (
        <>
          <path d="M119 76v46m0-41-32 32m32-32 32 32m-32 9-22 43m22-43 22 43" strokeWidth="10" />
          <path d="M106 76h26v40h-26Z" fill={peach} stroke="none" />
          <path d="M86 168h21m27 0h21" strokeWidth="7" />
        </>
      )}
      <path d="M54 178h132" stroke={gold} />
    </g>
  )
}

const scenes = {
  sun: (
    <g>
      <path d="M120 18v17m0 130v17M38 100H21m198 0h-17M62 42l12 12m92 92 12 12M62 158l12-12m92-92 12-12" stroke={gold} strokeWidth="7" />
      <circle cx="120" cy="100" r="51" fill={gold} />
      <path d="M91 75a37 37 0 0 1 36-12" stroke={cream} strokeWidth="6" />
    </g>
  ),
  moon: (
    <g>
      <path d="M144 28a72 72 0 1 0 42 119A66 66 0 0 1 144 28Z" fill={gold} />
      <path d="m185 38 3 9 9 3-9 3-3 9-3-9-9-3 9-3Zm19 56 2 6 7 2-7 2-2 7-2-7-6-2 6-2Z" fill={peach} stroke="none" />
    </g>
  ),
  mountain: (
    <g>
      <path d="m17 168 57-103 46 103Z" fill={leaf} />
      <path d="m70 168 65-139 75 139Z" fill={green} />
      <path d="m147 168 40-89 40 89Z" fill={peach} />
      <path d="m115 71 20-42 23 43-15-7-11 9-10-10Z" fill={cream} />
    </g>
  ),
  water: (
    <g>
      <path d="M112 22c-41 36 47 43 9 80-35 34 24 43-11 76h47c36-36-30-47 8-82 32-30-31-44-7-74Z" fill={leaf} />
      <path d="M130 30c-25 30 38 40 5 73s25 43-11 69M57 66l20 8M48 99l23-4M178 122l18 10M176 154l20 3" />
      <circle cx="58" cy="126" r="6" fill={gold} stroke="none" />
      <circle cx="187" cy="74" r="6" fill={peach} stroke="none" />
    </g>
  ),
  fire: (
    <g>
      <path d="M119 20c14 39 50 48 42 83 12-8 19-21 19-33 32 49 24 104-49 111-71 7-104-50-67-101 0 17 6 29 17 36-13-35 40-56 38-96Z" fill={peach} />
      <path d="M119 94c4 21 30 31 24 49 8-4 12-11 14-18 10 31-9 52-32 53-35 1-47-27-28-47-1 15 7 15 10 21-6-22 14-34 12-58Z" fill={gold} />
    </g>
  ),
  tree: (
    <g>
      <path d="M84 94c-32 1-39-41-13-53 0-30 46-38 58-13 28-21 61 1 57 28 34 14 19 56-10 55-9 24-42 23-56 7-17 14-40 2-36-24Z" fill={leaf} />
      <path d="m113 104 1 55-28 18m34-17 30 17m-36-18-1 20m2-59-25-30m28 14 26-28" strokeWidth="8" />
      <circle cx="73" cy="65" r="8" fill={gold} stroke="none" />
      <circle cx="164" cy="68" r="8" fill={peach} stroke="none" />
    </g>
  ),
  soil: (
    <g>
      <path d="M28 110q32-10 62 0t60-3q30-12 62 1v70H28Z" fill={peach} />
      <path d="M120 108V59m0 25c-25 0-39-16-36-32 23-1 36 12 36 32Zm0-13c24 0 36-15 33-30-21 0-33 11-33 30Z" fill={leaf} />
      <path d="M120 110v49m0-31-23 13-8 18m31-20 24 9 10 16m-34-17-12 20" />
      <path d="m47 134 9 3m121-10 10-3m-128 32 9-2m113 13 8-3" stroke={gold} strokeWidth="5" />
    </g>
  ),
  sky: (
    <g>
      <circle cx="120" cy="97" r="80" fill={cream} stroke="none" />
      <circle cx="76" cy="65" r="24" fill={gold} />
      <path d="M76 28v-9m-37 46h-9m20-26-7-7m59 7 7-7" stroke={gold} strokeWidth="5" />
      <path d="M128 107c-21 0-26-29-7-37 0-24 33-31 44-11 19-6 34 7 30 23 21 5 20 25 1 25Z" fill={cream} />
      <path d="M37 172q83-26 166 0" stroke={leaf} strokeWidth="6" />
      <path d="M71 129q10-11 20 0 10-11 20 0" />
    </g>
  ),
  cat: <IconScene icon={Cat} />,
  dog: <IconScene icon={Dog} fill={gold} />,
  bird: <IconScene icon={Bird} fill={gold} />,
  fish: <IconScene icon={Fish} fill={leaf} />,
  rabbit: <IconScene icon={Rabbit} />,
  horse: (
    <g>
      <path d="M181 104c27-14 34 14 30 41" strokeWidth="8" />
      <path d="m93 135-4 36H75m41-28-3 30H99m54-31 6 31h15m0-43 10 35h13" strokeWidth="7" />
      <ellipse cx="127" cy="112" rx="61" ry="34" fill={peach} />
      <path d="m78 118-15-50 21-19c20 13 26 37 27 57Z" fill={peach} />
      <path d="m84 49-7-19-8 17-15 2-18 20 3 15 14 4 31-17Z" fill={peach} />
      <path d="M86 49c18 12 25 31 27 49l-15 4c-1-21-7-36-16-45Z" fill={green} />
      <path d="M62 60h1m-17 16h3" strokeWidth="5" />
      <path d="M30 181h180" stroke={gold} />
    </g>
  ),
  cow: (
    <g>
      <path d="M187 104q22 3 18 35m0-5 5 13" strokeWidth="5" />
      <path d="M91 138v35h-14m36-30v30h-13m48-29v29h13m16-40v40h13" strokeWidth="7" />
      <path d="M124 143v14q12 10 24 0v-14" fill={peach} />
      <ellipse cx="129" cy="112" rx="61" ry="37" fill={cream} />
      <path d="M126 78c-16 4-20 24-6 30 20 9 37-7 28-22m11 38c-14 7-14 22 2 21 10-1 20-10 18-19Z" fill={leaf} stroke="none" />
      <path d="M53 64Q35 53 42 38l20 19m22 6q19-14 13-29L77 54" fill={gold} />
      <path d="M49 78q-25-20-24-1 5 17 26 13m37-13q26-20 25-1-5 17-26 13" fill={peach} />
      <path d="M49 66q19-19 39 0l-3 49H52Z" fill={cream} />
      <ellipse cx="68" cy="113" rx="25" ry="16" fill={peach} />
      <path d="M59 79h1m17 0h1m-21 34h2m17 0h2" strokeWidth="5" />
    </g>
  ),
  sheep: (
    <g>
      <path d="M79 139v35h-12m33-25v25h12m38-25v25h-12m35-36v36h12" strokeWidth="7" />
      <path d="M61 138c-22-3-26-24-12-38-13-17-2-37 17-34-2-21 26-30 39-13 15-20 40-16 46 4 21-11 43 5 37 25 23 8 24 33 4 45 5 22-22 35-38 20-15 19-43 18-53 1-17 12-39 9-40-10Z" fill={cream} />
      <path d="M166 92q-18-19-23-2 0 15 21 17m36-14q17-19 22-2-1 15-20 17" fill={peach} />
      <ellipse cx="183" cy="113" rx="23" ry="30" fill={peach} />
      <path d="M164 87q1-16 14-10 8-10 17 0 13-3 12 13Z" fill={cream} />
      <path d="M175 108h1m15 0h1m-14 17 5 4 5-4" />
      <path d="M72 96q9-14 18 0m23 27q10-14 20 0" stroke={leaf} />
    </g>
  ),
  insect: (
    <g>
      <path d="m100 84-24-4-14-15m36 39H68l-15 12m46 11-24 19-14 11m79-73 24-4 14-15m-36 39h30l15 12m-46 11 24 19 14 11" strokeWidth="5" />
      <path d="M111 32q-7-14-16-13m34 13q7-14 16-13" />
      <ellipse cx="120" cy="135" rx="32" ry="41" fill={peach} />
      <ellipse cx="120" cy="90" rx="24" ry="25" fill={leaf} />
      <circle cx="120" cy="48" r="21" fill={gold} />
      <path d="M120 110v62m-11-39h1m19 18h1m-17-107h1m12 0h1" strokeWidth="5" />
      <path d="M44 181q76-12 152 0" stroke={leaf} />
    </g>
  ),
  chicken: (
    <g>
      <path d="m165 91 24-27-4 30 22-12-14 34-21 16Z" fill={leaf} />
      <path d="m104 151-5 25m-15 5 15-5 14 5m33-30 1 25m-15 5 15-5 14 5" />
      <ellipse cx="126" cy="119" rx="52" ry="40" fill={gold} />
      <path d="M67 83v29q15 18 35 9l-7-44Z" fill={gold} />
      <ellipse cx="66" cy="91" rx="6" ry="12" fill={peach} />
      <circle cx="80" cy="70" r="24" fill={gold} />
      <path d="M65 51c-11-12 0-20 9-12-2-12 15-15 16-3 12-3 15 12 4 18" fill={peach} />
      <path d="m57 64-19 5 19 9Z" fill={peach} />
      <path d="M73 66h1m34 47q21-19 41 2-13 22-36 16" />
    </g>
  ),
  hand: (
    <g>
      <path d="M79 109V57c0-13 18-13 18 0v36-58c0-13 18-13 18 0v57-65c0-13 18-13 18 0v65-50c0-13 18-13 18 0v68l13-23c7-11 23-2 17 10l-22 44c-9 18-20 30-42 30-20 0-32-10-40-27l-20-33c-7-12 9-22 17-11Z" fill={peach} />
      <path d="M99 133c14-8 29-7 41 2m-36 16 30 2" />
    </g>
  ),
  foot: (
    <g>
      <path d="M101 80c-24 12-24 42-20 65 3 18 24 29 43 22 22-8 19-24 27-42 12-28-15-61-50-45Z" fill={peach} />
      <ellipse cx="149" cy="53" rx="16" ry="21" fill={gold} />
      <ellipse cx="120" cy="46" rx="10" ry="14" fill={peach} />
      <ellipse cx="98" cy="54" rx="9" ry="12" fill={peach} />
      <ellipse cx="81" cy="68" rx="8" ry="10" fill={peach} />
      <ellipse cx="70" cy="86" rx="7" ry="9" fill={peach} />
      <path d="M103 139c9 7 17 5 23-2" />
    </g>
  ),
  eye: (
    <g>
      <path d="M25 101c52-65 138-65 190 0-52 65-138 65-190 0Z" fill={cream} />
      <circle cx="120" cy="101" r="35" fill={peach} />
      <circle cx="120" cy="101" r="17" fill={green} />
      <circle cx="127" cy="92" r="6" fill={cream} stroke="none" />
      <path d="m61 65-9-16m45 0-3-17m45 17 4-17m35 33 10-16" />
    </g>
  ),
  ear: <EarDrawing />,
  mouth: (
    <g>
      <path d="M33 103c37-9 59-39 87-19 28-20 50 10 87 19-31 61-143 61-174 0Z" fill={peach} />
      <path d="M41 103c36-3 120-3 158 0-21 34-135 34-158 0Z" fill={green} />
      <path d="M67 103h106l-9 12H76Z" fill={cream} stroke="none" />
      <path d="M92 131c18-15 39-15 57-1-17 8-39 9-57 1Z" fill={peach} stroke="none" />
    </g>
  ),
  heart: <IconScene icon={Heart} />,
  head: (
    <g>
      <path d="M104 151v25h32v-25" fill={peach} />
      <ellipse cx="57" cy="103" rx="11" ry="16" fill={peach} />
      <ellipse cx="183" cy="103" rx="11" ry="16" fill={peach} />
      <circle cx="120" cy="96" r="59" fill={peach} />
      <path d="M64 88c-6-38 19-61 55-60 36-5 62 23 58 60l-18-20-14 7-16-18-18 14-16-11-16 23Z" fill={green} />
      <path d="M96 96h2m44 0h2m-24 0v18h7m-23 16q16 15 32 0" strokeWidth="4" />
      <path d="M85 179q35-14 70 0" stroke={leaf} strokeWidth="5" />
    </g>
  ),
  clothes: <IconScene icon={Shirt} fill={gold} />,
  car: <IconScene icon={CarFront} />,
  door: <IconScene icon={DoorOpen} fill={gold} />,
  apple: <IconScene icon={Apple} />,
  book: <BookDrawing />,
  pen: (
    <g>
      <path d="m145 30 22 13-58 100-22-13Z" fill={gold} />
      <path d="m132 53 22 13m-35 9 22 13m-35 9 22 13" />
      <path d="m87 130 22 13c-2 20-19 36-44 38 9-17 8-36 22-51Z" fill={green} />
      <path d="m87 151-14 21" stroke={cream} strokeWidth="2" />
      <path d="M132 174h45" stroke={peach} strokeWidth="7" />
    </g>
  ),
  cup: <IconScene icon={CupSoda} fill={gold} />,
  lamp: <IconScene icon={Lamp} fill={gold} />,
  rice: (
    <g>
      <ellipse cx="81" cy="40" rx="5" ry="11" transform="rotate(-30 81 40)" fill={cream} />
      <ellipse cx="128" cy="32" rx="5" ry="11" transform="rotate(25 128 32)" fill={cream} />
      <ellipse cx="163" cy="51" rx="5" ry="11" transform="rotate(-20 163 51)" fill={cream} />
      <path d="M45 100h150c-6 45-31 69-75 69s-69-24-75-69Z" fill={gold} />
      <ellipse cx="120" cy="100" rx="75" ry="22" fill={cream} />
      <path d="m72 96 9 6m16-15 4 9m17-2 7 8m19-13-5 9m23 0 8 5m-66 4 8 2m20-1 8-3" stroke={leaf} strokeWidth="4" />
      <path d="M103 171h34" strokeWidth="5" />
    </g>
  ),
  cloud: <IconScene icon={Cloud} fill={cream} />,
  rain: <IconScene icon={CloudRain} fill={cream} />,
  wheat: <IconScene icon={Wheat} fill={gold} />,
  food: <IconScene icon={Utensils} fill={gold} />,
  person: <IconScene icon={UserRound} />,
  people: <IconScene icon={Users} />,
  child: <IconScene icon={Baby} />,
  happy: <IconScene icon={Smile} fill={gold} />,
  listen: (
    <g>
      <EarDrawing />
      <path d="M184 73c12 13 12 32 0 45m16-61c21 23 21 54 0 77" stroke={gold} strokeWidth="6" />
    </g>
  ),
  speak: (
    <g>
      <path d="M97 174v-32c-26-7-41-29-39-57 2-32 26-53 55-49 29 4 42 24 41 48l15 24-18 4-3 24h-20v38" fill={peach} />
      <path d="M108 76h3m38 46h-13" strokeWidth="5" />
      <path d="m184 93 22-8m-23 26h25m-25 16 22 9" stroke={gold} strokeWidth="5" />
    </g>
  ),
  read: (
    <g>
      <circle cx="120" cy="44" r="23" fill={peach} />
      <path d="M77 104c0-38 86-38 86 0v62H77Z" fill={leaf} />
      <path d="M40 87c31-10 59-5 80 10 21-15 49-20 80-10v76c-30-10-58-5-80 10-22-15-50-20-80-10Z" fill={cream} />
      <path d="M120 97v76m-65-62 45 8m40 0 45-8m-130 22 45 8m40 0 45-8" />
      <ellipse cx="41" cy="127" rx="10" ry="17" fill={peach} />
      <ellipse cx="199" cy="127" rx="10" ry="17" fill={peach} />
    </g>
  ),
  write: (
    <g>
      <path d="M44 33h113l27 26v118H44Z" fill={cream} />
      <path d="M157 33v26h27M62 74h32M78 62v28m-16 18h56m-56 20h37m-37 20h59" stroke={leaf} />
      <path d="m139 116 38-63 12 7-39 63Z" fill={gold} />
      <path d="m139 116-4 16 15-9Z" fill={green} />
      <path d="M162 108c10-13 21-11 23-1 12-4 22 9 13 22l-16 16-27-9-11-17c-5-10 7-18 14-7l7 6" fill={peach} />
      <path d="m161 125 14 10m-2-17 14 9" />
    </g>
  ),
  walk: (
    <g>
      <circle cx="120" cy="44" r="18" fill={gold} />
      <path d="M109 73h23v48h-23Z" fill={peach} />
      <path d="m119 80-22 18-21 4m50-19 15 17 19 8m-40 11-16 25-21 20m37-45 19 18 13 29" strokeWidth="9" />
      <path d="M75 167h19m53 2h22" strokeWidth="7" />
      <path d="M44 181h152" stroke={gold} />
    </g>
  ),
  run: <PersonDrawing running />,
  stand: <PersonDrawing />,
  sit: <PersonDrawing sitting />,
  chair: <IconScene icon={Armchair} fill={gold} />,
  seeds: (
    <g fill={gold}>
      <circle cx="82" cy="78" r="14" />
      <circle cx="126" cy="68" r="14" />
      <circle cx="159" cy="103" r="14" />
      <circle cx="112" cy="122" r="14" />
      <circle cx="76" cy="143" r="14" />
    </g>
  ),
}

export function StoryScene({ scene, ...svgProps }) {
  return (
    <svg viewBox="0 0 240 200" fill="none" aria-hidden="true" {...svgProps}>
      <g stroke={green} strokeWidth="3.5" strokeLinecap="round" strokeLinejoin="round">
        {scenes[scene] ?? scenes.book}
      </g>
    </svg>
  )
}
