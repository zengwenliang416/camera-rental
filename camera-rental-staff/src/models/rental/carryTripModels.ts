export const UNREGISTERED_MODEL = '机型未登记'
export const STAND_MODEL_CODE = '支架'

export interface StandTagged {
  stand: boolean
  modelCode: string | null
}

export function needsStandTag(item: StandTagged) {
  return item.stand && item.modelCode?.trim() !== STAND_MODEL_CODE
}

export interface ModelTallyLine {
  equipmentModelCode?: string | null
}

export interface ModelTallyItem {
  label: string
  count: number
}

export function modelLabel(modelCode: string | null | undefined) {
  return modelCode?.trim() || UNREGISTERED_MODEL
}

export function modelTally(lines: readonly ModelTallyLine[]): ModelTallyItem[] {
  const counts = new Map<string, number>()
  for (const line of lines) {
    const label = modelLabel(line.equipmentModelCode)
    counts.set(label, (counts.get(label) ?? 0) + 1)
  }
  return Array.from(counts, ([label, count]) => ({ label, count }))
    .sort((a, b) => b.count - a.count || a.label.localeCompare(b.label, 'zh-CN'))
}

export function modelTallyText(lines: readonly ModelTallyLine[]) {
  return modelTally(lines).map(item => `${item.label} ×${item.count}`).join('　')
}
