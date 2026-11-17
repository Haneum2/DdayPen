// 일정 항목 공통: 불러오기·체크·고정, 진도율, 시간 표시. 플래너·캘린더·홈·과목 탭이 함께 쓴다.
import { useCallback, useEffect, useState } from 'react'
import { api } from '../../api/client.js'

/** 일정 항목과 과목을 함께 불러온다. update(id, { done | locked })는 화면을 먼저 바꾸고 실패하면 되돌린다. */
export function useTasks() {
  const [tasks, setTasks] = useState(null)
  const [subjects, setSubjects] = useState(null)
  const [error, setError] = useState(null)

  useEffect(() => {
    Promise.all([api('/tasks'), api('/subjects')]).then(
      ([t, s]) => {
        setTasks(t)
        setSubjects(s)
      },
      (e) => setError(e.data?.message ?? '일정을 불러오지 못했어요.'),
    )
  }, [])

  const update = useCallback(async (id, patch) => {
    const apply = (p) => setTasks((list) => list.map((t) => (t.id === id ? { ...t, ...p } : t)))
    apply(patch)
    try {
      apply(await api(`/tasks/${id}`, { method: 'PATCH', body: patch }))
    } catch (e) {
      apply(Object.fromEntries(Object.entries(patch).map(([k, v]) => [k, !v]))) // 값이 모두 true/false라 뒤집으면 원래대로
      setError(e.data?.message ?? '저장하지 못했어요. 다시 시도해 주세요.')
    }
  }, [])

  return { tasks, subjects, error, update }
}

/** 완료 분 / 전체 분 (배치 못 한 항목 포함) */
export function progress(tasks) {
  const total = tasks.reduce((sum, t) => sum + t.minutes, 0)
  const done = tasks.filter((t) => t.done).reduce((sum, t) => sum + t.minutes, 0)
  return { done, total, percent: total ? Math.round((done / total) * 100) : 0 }
}

/** 90 → "1시간 30분", 40 → "40분" */
export function formatMinutes(minutes) {
  const h = Math.floor(minutes / 60)
  const m = minutes % 60
  if (!h) return `${m}분`
  return m ? `${h}시간 ${m}분` : `${h}시간`
}

export const minutesOf = (tasks) => tasks.reduce((sum, t) => sum + t.minutes, 0)

/** [a, b, ...] → Map(key → items), 처음 나온 순서 유지 */
export function groupBy(items, keyOf) {
  const map = new Map()
  for (const item of items) {
    const key = keyOf(item)
    if (!map.has(key)) map.set(key, [])
    map.get(key).push(item)
  }
  return map
}

export const subjectMap = (subjects) => new Map((subjects ?? []).map((s) => [s.id, s]))
