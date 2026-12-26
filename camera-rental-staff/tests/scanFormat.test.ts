import assert from 'node:assert/strict'
// eslint-disable-next-line test/no-import-node-test -- 仓库没有 vitest，这个纯函数单测用 Node 内置运行器，不为它新增依赖
import { test } from 'node:test'
import { parseScanFormat } from '../src/services/scanner/scanFormat.ts'

test('App scanType names and other spellings map to the same symbology', () => {
  for (const spelling of ['EAN_8', 'EAN-8', 'ean8', 'Ean 8'])
    assert.deepEqual(parseScanFormat(spelling), { family: 'product', name: 'EAN-8' })
  assert.deepEqual(parseScanFormat('CODE_25'), { family: 'product', name: 'ITF' })
  assert.deepEqual(parseScanFormat('ITF'), { family: 'product', name: 'ITF' })
  assert.deepEqual(parseScanFormat('RSSEXPANDED'), parseScanFormat('RSS_EXPANDED'))
  assert.deepEqual(parseScanFormat('CODE_128'), { family: 'linear', name: 'Code 128' })
  assert.deepEqual(parseScanFormat('code-39'), { family: 'linear', name: 'Code 39' })
  assert.deepEqual(parseScanFormat('QR_CODE'), { family: 'matrix', name: '二维码' })
  assert.deepEqual(parseScanFormat('qrCode'), { family: 'matrix', name: '二维码' })
})

test('every product code the App decoder can return is a product code', () => {
  for (const scanType of ['EAN_8', 'EAN_13', 'UPC_A', 'UPC_E', 'CODE_25', 'RSS_14', 'RSSEXPANDED'])
    assert.equal(parseScanFormat(scanType)?.family, 'product', scanType)
  for (const scanType of ['CODE_128', 'CODE_39', 'CODE_93', 'CODABAR'])
    assert.equal(parseScanFormat(scanType)?.family, 'linear', scanType)
})

test('a missing or unknown scanType has no symbology', () => {
  assert.equal(parseScanFormat(undefined), undefined)
  assert.equal(parseScanFormat(''), undefined)
  assert.equal(parseScanFormat('SOMETHING_NEW'), undefined)
})
