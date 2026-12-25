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

function byLabelUnregisteredLast(a: string, b: string) {
  if (a === UNREGISTERED_MODEL || b === UNREGISTERED_MODEL)
    return Number(a === UNREGISTERED_MODEL) - Number(b === UNREGISTERED_MODEL)
  return a < b ? -1 : a > b ? 1 : 0
}

export function modelTally(lines: readonly ModelTallyLine[]): ModelTallyItem[] {
  const counts = new Map<string, number>()
  for (const line of lines) {
    const label = modelLabel(line.equipmentModelCode)
    counts.set(label, (counts.get(label) ?? 0) + 1)
  }
  return Array.from(counts, ([label, count]) => ({ label, count }))
    .sort((a, b) => b.count - a.count || byLabelUnregisteredLast(a.label, b.label))
}

export function modelTallyText(lines: readonly ModelTallyLine[]) {
  return modelTally(lines).map(item => `${item.label} ×${item.count}`).join('　')
}
