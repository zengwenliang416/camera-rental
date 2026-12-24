import assert from 'node:assert/strict'
// eslint-disable-next-line test/no-import-node-test -- 仓库没有 vitest，这个纯函数单测用 Node 内置运行器，不为它新增依赖
import { test } from 'node:test'
import { modelTally, modelTallyText, needsStandTag } from '../src/models/rental/carryTripModels.ts'

test('model tally counts every line once and keeps lines without a model under 机型未登记', () => {
  const lines = [
    ...Array.from({ length: 10 }, () => ({ equipmentModelCode: 'A6' })),
    ...Array.from({ length: 8 }, () => ({ equipmentModelCode: '支架' })),
    ...Array.from({ length: 5 }, () => ({ equipmentModelCode: 'X300P' })),
    { equipmentModelCode: null },
    { equipmentModelCode: '  ' },
    {},
  ]

  const tally = modelTally(lines)

  assert.deepEqual(tally, [
    { label: 'A6', count: 10 },
    { label: '支架', count: 8 },
    { label: 'X300P', count: 5 },
    { label: '机型未登记', count: 3 },
  ])
  assert.equal(tally.reduce((sum, item) => sum + item.count, 0), lines.length)
  assert.equal(modelTallyText(lines), 'A6 ×10　支架 ×8　X300P ×5　机型未登记 ×3')
})

test('model tally of an empty trip is empty', () => {
  assert.deepEqual(modelTally([]), [])
  assert.equal(modelTallyText([]), '')
})

test('models with the same count keep one order on every platform, with 机型未登记 last', () => {
  const lines = [{ equipmentModelCode: null }, { equipmentModelCode: '支架' }, { equipmentModelCode: 'X300P' }, { equipmentModelCode: 'A6' }]

  assert.equal(modelTallyText(lines), 'A6 ×1　X300P ×1　支架 ×1　机型未登记 ×1')
})

test('a stand is tagged 支架 unless its model code already says 支架', () => {
  assert.equal(needsStandTag({ stand: true, modelCode: '支架' }), false)
  assert.equal(needsStandTag({ stand: true, modelCode: 'MT055' }), true)
  assert.equal(needsStandTag({ stand: true, modelCode: null }), true)
  assert.equal(needsStandTag({ stand: false, modelCode: 'A6' }), false)
})
