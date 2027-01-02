export type CodeFamily = 'matrix' | 'linear' | 'product'

export interface ScanFormat {
  family: CodeFamily
  name: string
}

const FORMATS: Record<string, ScanFormat> = {
  QRCODE: { family: 'matrix', name: '二维码' },
  AZTEC: { family: 'matrix', name: 'Aztec' },
  DATAMATRIX: { family: 'matrix', name: 'Data Matrix' },
  PDF417: { family: 'matrix', name: 'PDF417' },
  MAXICODE: { family: 'matrix', name: 'MaxiCode' },
  WXCODE: { family: 'matrix', name: '小程序码' },
  CODE128: { family: 'linear', name: 'Code 128' },
  CODE39: { family: 'linear', name: 'Code 39' },
  CODE93: { family: 'linear', name: 'Code 93' },
  CODABAR: { family: 'linear', name: 'Codabar' },
  EAN8: { family: 'product', name: 'EAN-8' },
  EAN13: { family: 'product', name: 'EAN-13' },
  UPCA: { family: 'product', name: 'UPC-A' },
  UPCE: { family: 'product', name: 'UPC-E' },
  UPCEANEXTENSION: { family: 'product', name: 'UPC/EAN 附加码' },
  CODE25: { family: 'product', name: 'ITF' },
  ITF: { family: 'product', name: 'ITF' },
  RSS14: { family: 'product', name: 'GS1 DataBar' },
  RSSEXPANDED: { family: 'product', name: 'GS1 DataBar Expanded' },
}

/** App 端 uni.scanCode 的 scanType 写作 EAN_8、CODE_128 等，ITF 码返回 CODE_25。 */
export function parseScanFormat(scanType: unknown): ScanFormat | undefined {
  return typeof scanType === 'string' ? FORMATS[scanType.toUpperCase().replace(/[^A-Z0-9]/g, '')] : undefined
}
