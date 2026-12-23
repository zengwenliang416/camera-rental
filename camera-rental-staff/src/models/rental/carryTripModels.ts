export const UNREGISTERED_MODEL = '机型未登记'

export interface ModelTallyLine {
  equipmentModelCode?: string | null
}

export interface ModelTallyItem {
  label: string
  count: number
}

export function modelTally(lines: readonly ModelTallyLine[]): ModelTallyItem[] {
  const counts = new Map<string, number>()
  for (const line of lines) {
    const label = line.equipmentModelCode?.trim() || UNREGISTERED_MODEL
    counts.set(label, (counts.get(label) ?? 0) + 1)
  }
  return Array.from(counts, ([label, count]) => ({ label, count }))
    .sort((a, b) => b.count - a.count || a.label.localeCompare(b.label, 'zh-CN'))
}

export function modelTallyText(lines: readonly ModelTallyLine[]) {
  return modelTally(lines).map(item => `${item.label} ×${item.count}`).join('　')
}
