import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { isAxiosError } from 'axios'
import api from './api/axios'

type Status = 'QUEUED' | 'PROCESSING' | 'COMPLETED' | 'COMPLETED_WITH_ERRORS' | 'FAILED'
type Job = {
  id: number; originalFilename: string; status: Status; totalRows: number; processedRows: number
  successfulRows: number; failedRows: number; errorMessage: string | null; createdAt: string
}
type RowError = { rowNumber: number; code: string; reason: string }
type Department = { id: number; departmentName: string }
type Page<T> = { content: T[]; totalPages: number; totalElements: number }
type Envelope<T> = { data: T }

const API = '/imports'
const MAX_BYTES = 1024 * 1024
const labels: Record<Status, string> = {
  QUEUED: 'Queued', PROCESSING: 'Processing', COMPLETED: 'Completed',
  COMPLETED_WITH_ERRORS: 'Completed with errors', FAILED: 'Failed',
}
const classes: Record<Status, string> = {
  QUEUED: 'inactive', PROCESSING: 'leave-pending', COMPLETED: 'filled',
  COMPLETED_WITH_ERRORS: 'leave-pending', FAILED: 'leave-rejected',
}
const headers = (token: string) => ({ Authorization: 'Bearer ' + token })
const running = (job: Job) => job.status === 'QUEUED' || job.status === 'PROCESSING'
const message = (error: unknown) => isAxiosError<{ message?: string }>(error)
  ? error.response?.data?.message || (error.response?.status === 401 ? 'Sign in again to continue.' : 'Unable to complete the import action.')
  : 'Unable to complete the import action.'

function Badge({ status }: { status: Status }) {
  return <span className={'status ' + classes[status]}>{labels[status]}</span>
}

export default function Imports({ token }: { token: string }) {
  const [file, setFile] = useState<File | null>(null)
  const [fileKey, setFileKey] = useState(0)
  const [sending, setSending] = useState(false)
  const [uploadProblem, setUploadProblem] = useState('')
  const [notice, setNotice] = useState('')
  const [page, setPage] = useState(0)
  const [listing, setListing] = useState<Page<Job> | null>(null)
  const [loading, setLoading] = useState(true)
  const [problem, setProblem] = useState('')
  const [revision, setRevision] = useState(0)
  const [selection, setSelection] = useState<number | null>(null)
  const [showDepartments, setShowDepartments] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    let timer = 0
    async function load() {
      try {
        const { data } = await api.get<Envelope<Page<Job>>>(API + '/jobs', {
          headers: headers(token), signal: controller.signal, params: { page },
        })
        if (controller.signal.aborted) return
        setListing(data.data); setProblem('')
        if (data.data.content.some(running)) timer = window.setTimeout(() => void load(), 1500)
      } catch (error) {
        if (!controller.signal.aborted) setProblem(message(error))
      } finally {
        if (!controller.signal.aborted) setLoading(false)
      }
    }
    void load()
    return () => { controller.abort(); window.clearTimeout(timer) }
  }, [token, page, revision])

  function refresh() {
    setLoading(true); setProblem(''); setRevision(value => value + 1)
  }

  async function upload(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!file || sending) return
    setUploadProblem(''); setNotice('')
    if (!file.name.toLowerCase().endsWith('.csv') || file.size === 0 || file.size > MAX_BYTES) {
      setUploadProblem('Choose a non-empty CSV file up to 1 MB.')
      return
    }
    setSending(true)
    try {
      const form = new FormData()
      form.append('file', file)
      const { data } = await api.post<Envelope<Job>>(API + '/employees', form, {
        headers: { ...headers(token), 'Content-Type': 'multipart/form-data' },
      })
      setSelection(data.data.id); setPage(0); refresh()
      setFile(null); setFileKey(value => value + 1)
      setNotice('Import queued. You can leave this screen while it runs.')
    } catch (error) {
      setUploadProblem(message(error))
    } finally {
      setSending(false)
    }
  }

  async function downloadTemplate() {
    setUploadProblem('')
    try {
      const { data } = await api.get<Blob>(API + '/employees/template', { headers: headers(token), responseType: 'blob' })
      const url = URL.createObjectURL(data)
      const link = document.createElement('a')
      link.href = url
      link.download = 'employee-import-template.csv'
      link.click()
      window.setTimeout(() => URL.revokeObjectURL(url), 1000)
    } catch (error) {
      setUploadProblem(message(error))
    }
  }

  return <main className="workspace">
    <div className="heading">
      <div><h1>Bulk employee import</h1><p>Upload a CSV to create employee records and review any rejected rows.</p></div>
      <button type="button" onClick={() => void downloadTemplate()}>Download CSV template</button>
    </div>

    <section className="panel import-upload" aria-label="Upload employee CSV">
      <h2>Upload employee CSV</h2>
      <p>Use UTF-8, up to 1 MB and 1,000 data rows. Dates use YYYY-MM-DD. Existing employees are skipped and reported as errors.</p>
      <div className="import-format">
        <span>Use numeric IDs for departments and any optional manager or position.</span>
        <button type="button" onClick={() => setShowDepartments(true)}>Look up departments</button>
      </div>
      {uploadProblem && <p className="error" role="alert">{uploadProblem}</p>}
      <form className="import-upload-form" onSubmit={upload}>
        <label>Employee CSV<input key={fileKey} type="file" name="file" accept=".csv,text/csv" required disabled={sending}
          onChange={event => { setFile(event.target.files?.[0] ?? null); setUploadProblem('') }} /></label>
        <button className="primary" disabled={sending || !file}>{sending ? 'Uploading…' : 'Queue import'}</button>
      </form>
    </section>

    {notice && <p className="notice" role="status">{notice}</p>}
    <section className="panel" aria-label="Import history" aria-busy={loading}>
      <div className="filters leave-list-heading"><h2>My import jobs</h2><button onClick={refresh} disabled={loading}>Refresh</button></div>
      {problem && <p className="error" role="alert">{problem}</p>}
      <div className="table-scroll">
        <table><thead><tr><th>File</th><th>Status</th><th>Processed</th><th>Imported</th><th>Failed</th><th>Action</th></tr></thead>
          <tbody>{listing?.content.map(job => <tr key={job.id}>
            <td><strong className="import-file-name">{job.originalFilename}</strong><small>{new Date(job.createdAt).toLocaleString()}</small></td>
            <td><Badge status={job.status} /></td><td>{job.totalRows ? job.processedRows + ' / ' + job.totalRows : '—'}</td>
            <td>{job.successfulRows}</td><td>{job.failedRows}</td>
            <td><button onClick={() => setSelection(job.id)}>View job</button></td>
          </tr>)}
          {!listing?.content.length && <tr><td className="empty" colSpan={6}>
            {loading ? 'Loading import history…' : problem ? 'Import history unavailable.' : 'No imports yet.'}
          </td></tr>}</tbody>
        </table>
      </div>
      <div className="pagination"><span>Page {page + 1} of {Math.max(1, listing?.totalPages ?? 1)}</span>
        <div className="actions">
          <button disabled={page === 0 || loading} onClick={() => { setPage(page - 1); setLoading(true) }}>Previous</button>
          <button disabled={loading || page + 1 >= (listing?.totalPages ?? 0)} onClick={() => { setPage(page + 1); setLoading(true) }}>Next</button>
        </div>
      </div>
    </section>
    {selection !== null && <JobDialog token={token} id={selection} onClose={() => { setSelection(null); refresh() }} />}
    {showDepartments && <DepartmentDialog token={token} onClose={() => setShowDepartments(false)} />}
  </main>
}

function JobDialog({ token, id, onClose }: { token: string; id: number; onClose: () => void }) {
  const [job, setJob] = useState<Job | null>(null)
  const [errors, setErrors] = useState<Page<RowError> | null>(null)
  const [page, setPage] = useState(0)
  const [problem, setProblem] = useState('')
  const [revision, setRevision] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    let timer = 0
    const endpoint = API + '/jobs/' + id
    const config = { headers: headers(token), signal: controller.signal }
    async function load() {
      let pollAgain = false
      try {
        const { data } = await api.get<Envelope<Job>>(endpoint, config)
        if (controller.signal.aborted) return
        setJob(data.data)
        pollAgain = running(data.data)
        if (data.data.failedRows > 0) {
          const failurePage = await api.get<Envelope<Page<RowError>>>(endpoint + '/errors', {
            ...config, params: { page, size: 10 },
          })
          if (!controller.signal.aborted) setErrors(failurePage.data.data)
        }
        if (!controller.signal.aborted) setProblem('')
      } catch (error) {
        if (!controller.signal.aborted) setProblem(message(error))
      } finally {
        if (pollAgain && !controller.signal.aborted) timer = window.setTimeout(() => void load(), 1000)
      }
    }
    void load()
    return () => { controller.abort(); window.clearTimeout(timer) }
  }, [id, page, revision, token])

  return <dialog className="import-dialog" ref={element => { if (element && !element.open) element.showModal() }}
    aria-labelledby="import-job-title" onCancel={event => { event.preventDefault(); onClose() }}>
    <h2 id="import-job-title">Import job #{id}</h2>
    {problem && <p className="error" role="alert">{problem} <button onClick={() => setRevision(value => value + 1)}>Retry</button></p>}
    {!job && !problem && <p role="status">Loading job…</p>}
    {job && <div className="import-job-body">
      <div className="import-job-summary"><strong className="import-file-name">{job.originalFilename}</strong><Badge status={job.status} /></div>
      {job.totalRows > 0 && <>
        <progress aria-label="Rows processed" value={job.processedRows} max={job.totalRows} />
        <p>{job.processedRows} of {job.totalRows} processed · {job.successfulRows} imported · {job.failedRows} failed</p>
      </>}
      {job.status === 'QUEUED' && <p role="status">Waiting for the import worker.</p>}
      {job.errorMessage && <p className="error" role="alert">{job.errorMessage}</p>}
      {errors && errors.totalElements > 0 && <section aria-label="Rejected CSV rows">
        <h3>Failed rows</h3>
        <div className="table-scroll"><table>
          <thead><tr><th>CSV line</th><th>Error</th><th>Reason</th></tr></thead>
          <tbody>{errors.content.map(row => <tr key={row.rowNumber}><td>{row.rowNumber}</td>
            <td>{row.code === 'CONFLICT' ? 'Conflict' : 'Validation'}</td><td>{row.reason}</td></tr>)}</tbody>
        </table></div>
        {errors.totalPages > 1 && <div className="pagination"><span>Page {page + 1} of {errors.totalPages}</span><div className="actions">
          <button disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</button>
          <button disabled={page + 1 >= errors.totalPages} onClick={() => setPage(page + 1)}>Next</button>
        </div></div>}
      </section>}
    </div>}
    <div className="dialog-actions"><button onClick={onClose}>Close</button></div>
  </dialog>
}

function DepartmentDialog({ token, onClose }: { token: string; onClose: () => void }) {
  const [page, setPage] = useState(0)
  const [result, setResult] = useState<Page<Department> | null>(null)
  const [problem, setProblem] = useState('')
  useEffect(() => {
    const controller = new AbortController()
    api.get<Envelope<Page<Department>>>('/departments', {
      headers: headers(token), params: { active: true, page }, signal: controller.signal,
    }).then(response => {
      if (!controller.signal.aborted) setResult(response.data.data)
    }).catch(error => { if (!controller.signal.aborted) setProblem(message(error)) })
    return () => controller.abort()
  }, [token, page])
  return <dialog ref={element => { if (element && !element.open) element.showModal() }}
    aria-labelledby="import-departments-title" onCancel={event => { event.preventDefault(); onClose() }}>
    <h2 id="import-departments-title">Active department IDs</h2>
    {problem && <p className="error" role="alert">{problem}</p>}
    {!result && !problem && <p role="status">Loading departments…</p>}
    {result && <><table><thead><tr><th>ID</th><th>Department</th></tr></thead>
      <tbody>{result.content.map(department => <tr key={department.id}><td>{department.id}</td><td>{department.departmentName}</td></tr>)}
        {!result.content.length && <tr><td colSpan={2}>No active departments found.</td></tr>}
      </tbody></table>
      {result.totalPages > 1 && <div className="pagination"><span>Page {page + 1} of {result.totalPages}</span><div className="actions">
        <button disabled={page === 0} onClick={() => { setProblem(''); setPage(page - 1) }}>Previous</button>
        <button disabled={page + 1 >= result.totalPages} onClick={() => { setProblem(''); setPage(page + 1) }}>Next</button>
      </div></div>}
    </>}
    <div className="dialog-actions"><button onClick={onClose}>Close</button></div>
  </dialog>
}