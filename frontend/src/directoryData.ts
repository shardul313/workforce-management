import { useEffect, useState } from 'react'
import { isAxiosError } from 'axios'
import api from './api/axios'

export type Page<T> = { content: T[]; totalPages: number; totalElements: number }
type Envelope<T> = { data: T }
export const auth = (token: string) => ({ Authorization: 'Bearer ' + token })
export const errorText = (error: unknown) => {
  if (isAxiosError<Envelope<Record<string, string>> & { message?: string }>(error)) {
    const payload = error.response?.data
    if (payload?.message === 'Validation failed' && payload.data) {
      return Object.entries(payload.data).map(([field, message]) => field + ' ' + message).join('. ')
    }
    return payload?.message || (error.response?.status === 401 ? 'Sign in again to continue.' : 'Unable to complete the request.')
  }
  return error instanceof Error ? error.message : 'Unable to complete the request.'
}

export async function read<T>(token: string, url: string, signal?: AbortSignal, params?: object) {
  const response = await api.get<Envelope<T>>(url, { headers: auth(token), signal, params })
  return response.data.data
}

export async function readAll<T>(token: string, path: string, signal: AbortSignal, params: object = {}) {
  const items: T[] = []
  let page = 0
  do {
    const result = await read<Page<T>>(token, path, signal, { ...params, page, size: 100 })
    items.push(...result.content)
    page += 1
    if (page >= result.totalPages) return items
  } while (!signal.aborted)
  return items
}

type LoadState<T> = { key: string; data: T | null; problem: string }
export function useRead<T>(token: string, path: string | null, revision = 0) {
  const key = JSON.stringify([token, path, revision])
  const [result, setResult] = useState<LoadState<T> | null>(null)
  useEffect(() => {
    if (!path) return
    const controller = new AbortController()
    read<T>(token, path, controller.signal).then(data => {
      if (!controller.signal.aborted) setResult({ key, data, problem: '' })
    }).catch(error => {
      if (!controller.signal.aborted) setResult({ key, data: null, problem: errorText(error) })
    })
    return () => controller.abort()
  }, [token, path, key])
  const current = result?.key === key ? result : null
  return { data: current?.data ?? null, problem: current?.problem ?? '', loading: !!path && !current }
}

export function pageUrl(path: string, page: number, filters: Record<string, string> = {}) {
  const params = new URLSearchParams({ page: String(page) })
  Object.entries(filters).forEach(([name, value]) => { if (value) params.set(name, value) })
  return path + '?' + params
}

export const text = (form: FormData, field: string) => String(form.get(field) ?? '')
export const optional = (form: FormData, field: string) => text(form, field).trim() || null
export const id = (form: FormData, field: string) => Number(form.get(field)) || null
export const displayDate = (value?: string | null) => value
  ? new Date(value.length === 10 ? value + 'T00:00:00' : value).toLocaleDateString()
  : '—'
