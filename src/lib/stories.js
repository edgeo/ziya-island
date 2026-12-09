import stories from '../data/character-stories.json' with { type: 'json' };
import scenes from '../data/story-scenes.json' with { type: 'json' };

export const CHARACTER_STORIES = stories;
export const STORY_DURATION_MS = 6000;
export const STORY_LABELS = {
  pictograph: '看图变字',
  components: '部件拼字',
  count: '数一数',
  meaning: '词语联想',
};

export function getCharacterStory(entry) {
  return stories[entry.char] ?? {
    kind: 'meaning',
    scene: 'book',
    frames: [entry.words[0], entry.meaning, `一起读：“${entry.char}”。`],
  };
}

export function validateCharacterStory(story) {
  const issues = [];
  if (!story || !Object.hasOwn(STORY_LABELS, story.kind)) return ['故事类型无效。'];
  if (!scenes.includes(story.scene)) issues.push('故事图形未收录。');
  if (!Array.isArray(story.frames) || story.frames.length !== 3
    || !story.frames.every(text => typeof text === 'string' && text.trim().length > 0 && Array.from(text).length <= 60)) {
    issues.push('故事需要三句简短说明。');
  }
  if (story.durationMs !== undefined
    && (!Number.isInteger(story.durationMs) || story.durationMs < 3000 || story.durationMs > 12000)) {
    issues.push('故事时长须在 3 至 12 秒之间。');
  }
  if (story.kind === 'pictograph' && (!story.source?.title || !/^https:\/\//.test(story.source?.url)
    || !Array.isArray(story.sketch) || story.sketch.length === 0)) {
    issues.push('象形故事需要参考来源和图形示意。');
  }
  if (story.sketch !== undefined && (!Array.isArray(story.sketch)
    || !story.sketch.every(path => typeof path === 'string' && /^M[\d\s.,MLCQAZHVSTmlcqazhvst+\-]+$/.test(path)))) {
    issues.push('示意线条必须是 SVG 路径数据。');
  }
  if (story.kind === 'components' && (!Array.isArray(story.parts) || story.parts.length < 2
    || story.parts.length > 3 || !story.parts.every(part => typeof part === 'string' && /^\p{Script=Han}$/u.test(part))
    || !['horizontal', 'vertical'].includes(story.layout))) {
    issues.push('拼字故事需要两三个部件及排列方向。');
  }
  if (story.kind === 'count' && (!Number.isInteger(story.count) || story.count < 1 || story.count > 10)) {
    issues.push('数量故事须使用 1 至 10 的数量。');
  }
  return issues;
}
