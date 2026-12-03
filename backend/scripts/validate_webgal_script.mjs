import fs from 'node:fs';
import SceneParser, { ADD_NEXT_ARG_LIST, SCRIPT_CONFIG } from '../../WebGAL/packages/parser/build/es/index.js';

const file = process.argv[2];
const text = fs.readFileSync(file, 'utf8');
const parser = new SceneParser(
  () => {},
  (fileName) => fileName,
  ADD_NEXT_ARG_LIST,
  SCRIPT_CONFIG,
);
const result = parser.parse(text, 'start', '/start.txt');
const sentences = result.sentenceList ?? [];
const counts = {};
for (const sentence of sentences) {
  const key = sentence.commandRaw ?? String(sentence.command);
  counts[key] = (counts[key] ?? 0) + 1;
}
const labels = sentences
  .filter((sentence) => sentence.commandRaw === 'label')
  .map((sentence) => sentence.content);
const jumps = sentences
  .filter((sentence) => sentence.commandRaw === 'jumpLabel')
  .map((sentence) => sentence.content);
const missingLabels = [...new Set(jumps)].filter((label) => !labels.includes(label));

// ArkGalGame-specific structural checks. They catch the two regressions that
// an AI rewrite tends to introduce: a correct-answer branch that falls through
// into the next branch, and a score cap below the good-ending threshold.
const rawLines = text.split(/\r?\n/);
const scoreIncrements = rawLines
  .map((line) => line.match(/^setVar:score=score\+(\d+);/))
  .filter(Boolean)
  .map((match) => Number(match[1]));
const scoreMax = scoreIncrements.reduce((total, value) => total + value, 0);
const goodThresholdMatch = text.match(/jumpLabel:good_end\s+-when=score>=(\d+);/);
const goodEndingThreshold = goodThresholdMatch ? Number(goodThresholdMatch[1]) : null;
const questionCount = rawLines.filter((line) => /^choose:/.test(line)).length;
const pointsPerQuestion = scoreIncrements[0] ?? 20;
const expectedThreshold = Math.ceil(questionCount * 0.6) * pointsPerQuestion;

const labelBlocks = [];
let currentBlock = null;
for (const line of rawLines) {
  const match = line.match(/^label:([A-Za-z0-9_]+);/);
  if (match) {
    if (currentBlock) labelBlocks.push(currentBlock);
    currentBlock = { name: match[1], lines: [] };
  } else if (currentBlock) {
    currentBlock.lines.push(line);
  }
}
if (currentBlock) labelBlocks.push(currentBlock);

const warnings = [];
if (goodEndingThreshold !== null && scoreMax < goodEndingThreshold) {
  warnings.push(
    `最高可得 ${scoreMax} 分，低于好结局阈值 ${goodEndingThreshold}，good_end 不可达`,
  );
}
if (scoreIncrements.length !== questionCount) {
  warnings.push(
    `题目数量 ${questionCount} 与加分次数 ${scoreIncrements.length} 不一致，正确分支可能漏加分`,
  );
}
if (goodEndingThreshold !== null && goodEndingThreshold !== expectedThreshold) {
  warnings.push(
    `好结局阈值 ${goodEndingThreshold} 与按 ${questionCount} 道题计算的 ${expectedThreshold} 不一致`,
  );
}
for (const block of labelBlocks) {
  if (!/^[AB](?:\d+|N)$/.test(block.name)) continue;
  const hasExit = block.lines.some(
    (line) => /^jumpLabel:/.test(line) || /^end;/.test(line),
  );
  if (!hasExit) {
    warnings.push(`label:${block.name} 分支没有 jumpLabel/end，可能错误落入下一个分支`);
  }
}

const chooseTargets = [];
for (let index = 0; index < rawLines.length; index += 1) {
  const chooseMatch = rawLines[index].match(/^choose:(.+);$/);
  if (!chooseMatch) continue;
  const targets = chooseMatch[1]
    .split('|')
    .map((option) => {
      const separator = option.lastIndexOf(':');
      return separator >= 0 ? option.slice(separator + 1).trim() : '';
    })
    .filter(Boolean);
  chooseTargets.push(...targets);
  let nextLabel = null;
  for (let next = index + 1; next < rawLines.length; next += 1) {
    const labelMatch = rawLines[next].match(/^label:([A-Za-z0-9_]+);/);
    if (labelMatch) {
      nextLabel = labelMatch[1];
      break;
    }
  }
  if (nextLabel && !targets.includes(nextLabel)) {
    warnings.push(
      `choose 目标 [${targets.join(', ')}] 不包含紧随其后的 label:${nextLabel}，可能跳回旧题目`,
    );
  }
}
const missingChooseLabels = [...new Set(chooseTargets)].filter(
  (label) => !labels.includes(label),
);

console.log(JSON.stringify({
  file,
  sentences: sentences.length,
  counts,
  labels,
  jumps,
  chooseTargets,
  missingLabels,
  missingChooseLabels,
  questionCount,
  expectedThreshold,
  score: {
    increments: scoreIncrements,
    max: scoreMax,
    pointsPerQuestion,
    goodEndingThreshold,
    goodEndingReachable: goodEndingThreshold === null || scoreMax >= goodEndingThreshold,
  },
  warnings,
  first: sentences[0],
  last: sentences[sentences.length - 1],
}, null, 2));
if (missingLabels.length > 0 || missingChooseLabels.length > 0 || warnings.length > 0) {
  process.exitCode = 2;
}
