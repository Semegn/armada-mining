// Copies the website's English texts and languages (src/App.jsx) into Kotlin.
//   node android/scripts/generate-texts.mjs
import { writeFileSync } from 'node:fs';
import { sandbox } from './website.mjs';

const { EN_STRINGS, SUPPORTED_LOCALES } = sandbox(['EN_STRINGS', 'SUPPORTED_LOCALES']);
const q = (s) => `"${s.replace(/\\/g, '\\\\').replace(/"/g, '\\"').replace(/\$/g, '\\$').replace(/\n/g, '\\n')}"`;
const out = `package com.armadamining.core

// Made by android/scripts/generate-texts.mjs from src/App.jsx. Run that again after a text changes on the website.

class Language(val code: String, val name: String)

val SUPPORTED_LOCALES = listOf(
${SUPPORTED_LOCALES.map((l) => `    Language(${q(l.code)}, ${q(l.name)}),`).join('\n')}
)

val EN_STRINGS: Map<String, String> = linkedMapOf(
${Object.entries(EN_STRINGS).map(([k, v]) => `    ${q(k)} to ${q(v)},`).join('\n')}
)
`;
writeFileSync(new URL('../core/src/main/kotlin/com/armadamining/core/Texts.kt', import.meta.url), out);
console.log(`${Object.keys(EN_STRINGS).length} texts, ${SUPPORTED_LOCALES.length} languages`);
