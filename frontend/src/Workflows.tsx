import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { isAxiosError } from 'axios'
import api from './api/axios'

type Role = 'DIRECT_MANAGER' | 'HR_ADMIN'
type StepInput = { name: string; approverType: Role }
type Step = StepInput & { order: number }
type Version = { id: number; version: number; name: string; active: boolean; createdAt: string }
type Detail = { workflow: Version; steps: Step[] }
type Page = { content: Version[]; totalPages: number }
type Envelope<T> = { data: T }

const API = '/admin/workflows'
const labels: Record<Role, string> = { DIRECT_MANAGER: 'Direct manager', HR_ADMIN: 'HR administrator' }
const headersFor = (token: string) => ({ Authorization: 'Bearer ' + token })
const errorMessage = (error: unknown) => isAxiosError<{ message?: string }>(error)
  ? error.response?.data?.message || (error.response?.status === 401 ? 'Sign in again to continue.' : 'Unable to complete the workflow action.')
  : 'Unable to complete the workflow action.'

function Steps({ steps }: { steps: Step[] }) {
  return <ol className="workflow-steps">
    {steps.map(step => <li key={step.order}><div><strong>{step.name}</strong><small>{labels[step.approverType]}</small></div></li>)}
  </ol>
}

export default function Workflows({ token }: { token: string }) {
  const [active, setActive] = useState<Detail | null>(null)
  const [page, setPage] = useState(0)
  const [versions, setVersions] = useState<Page | null>(null)
  const [loading, setLoading] = useState(true)
  const [problem, setProblem] = useState('')
  const [notice, setNotice] = useState('')
  const [revision, setRevision] = useState(0)
  const [modal, setModal] = useState<'new' | number | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    const config = { headers: headersFor(token), signal: controller.signal }
    const activeRequest = api.get<Envelope<Detail>>(API + '/active', config).catch(error => {
      if (isAxiosError(error) && error.response?.status === 404) return null
      throw error
    })
    Promise.all([api.get<Envelope<Page>>(API, { ...config, params: { page } }), activeRequest])
      .then(([listing, current]) => {
        if (controller.signal.aborted) return
        setActive(current?.data.data ?? null)
        setVersions(listing.data.data)
      }).catch(error => {
        if (!controller.signal.aborted) setProblem(errorMessage(error))
      }).finally(() => {
        if (!controller.signal.aborted) setLoading(false)
      })
    return () => controller.abort()
  }, [page, revision, token])

  function refresh() {
    setLoading(true); setProblem(''); setRevision(value => value + 1)
  }

  function saved(result: string) {
    setModal(null); setNotice(result); setPage(0); refresh()
  }

  return <main className="workspace workflows">
    <div className="heading">
      <div><h1>Approval workflows</h1><p>Configure who reviews new leave requests and in what order.</p></div>
      <button className="primary" onClick={() => setModal('new')}>+ New version</button>
    </div>
    {notice && <p className="notice" role="status">{notice}</p>}
    {problem && <p className="error" role="alert">{problem} <button onClick={refresh}>Retry</button></p>}
    <section className="panel workflow-active" aria-label="Active leave workflow" aria-busy={loading}>
      <div className="leave-section-heading"><h2>Active leave workflow</h2>
        {active && <span className="status filled">Version {active.workflow.version}</span>}</div>
      {active ? <><p><strong>{active.workflow.name}</strong></p><Steps steps={active.steps} /></>
        : !problem && <p>{loading ? 'Loading workflow…' : 'No active version.'}</p>}
    </section>

    <section className="panel" aria-label="Workflow versions" aria-busy={loading}>
      <div className="filters leave-list-heading"><h2>Version history</h2></div>
      <div className="table-scroll"><table><thead><tr><th>Version</th><th>Name</th><th>Status</th><th>Created</th><th>Action</th></tr></thead>
        <tbody>{versions?.content.map(item => <tr key={item.id}>
          <td><strong>{item.version}</strong></td><td>{item.name}</td>
          <td><span className={'status ' + (item.active ? 'filled' : 'inactive')}>{item.active ? 'Active' : 'Inactive'}</span></td>
          <td>{new Date(item.createdAt).toLocaleDateString()}</td>
          <td><button onClick={() => setModal(item.id)} disabled={loading || !!problem}>View version</button></td>
        </tr>)}
        {!versions?.content.length && <tr><td className="empty" colSpan={5}>{loading ? 'Loading versions…' : problem ? 'Versions unavailable.' : 'No workflow versions found.'}</td></tr>}
        </tbody></table></div>
      <div className="pagination"><span>Page {page + 1} of {Math.max(1, versions?.totalPages ?? 1)}</span>
        <div className="actions">
          <button disabled={loading || page === 0} onClick={() => { setPage(page - 1); setLoading(true); setProblem('') }}>Previous</button>
          <button disabled={loading || page + 1 >= (versions?.totalPages ?? 0)} onClick={() => { setPage(page + 1); setLoading(true); setProblem('') }}>Next</button>
        </div>
      </div>
    </section>
    {modal !== null && <VersionDialog choice={modal} token={token} active={active}
      onClose={() => { setModal(null); refresh() }} onSaved={saved} />}
  </main>
}

function VersionDialog({ choice, token, active, onClose, onSaved }: {
  choice: 'new' | number; token: string; active: Detail | null
  onClose: () => void; onSaved: (message: string) => void
}) {
  const [version, setVersion] = useState<Detail | null>(null)
  const [withManager, setWithManager] = useState(active?.steps.some(step => step.approverType === 'DIRECT_MANAGER') ?? true)
  const [hrFirst, setHrFirst] = useState(active?.steps[0]?.approverType === 'HR_ADMIN' && active.steps.length > 1)
  const [hrName, setHrName] = useState(active?.steps.find(step => step.approverType === 'HR_ADMIN')?.name ?? 'HR approval')
  const [managerName, setManagerName] = useState(active?.steps.find(step => step.approverType === 'DIRECT_MANAGER')?.name ?? 'Manager approval')
  const [confirm, setConfirm] = useState(false)
  const [busy, setBusy] = useState(false)
  const [problem, setProblem] = useState('')
  const isNew = choice === 'new'
  const order: Role[] = !withManager ? ['HR_ADMIN'] : hrFirst ? ['HR_ADMIN', 'DIRECT_MANAGER'] : ['DIRECT_MANAGER', 'HR_ADMIN']

  useEffect(() => {
    if (choice === 'new') return
    const controller = new AbortController()
    api.get<Envelope<Detail>>(API + '/' + choice, { headers: headersFor(token), signal: controller.signal })
      .then(({ data }) => { if (!controller.signal.aborted) setVersion(data.data) })
      .catch(error => { if (!controller.signal.aborted) setProblem(errorMessage(error)) })
    return () => controller.abort()
  }, [choice, token])

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    setBusy(true); setProblem('')
    try {
      await api.post(API, {
        name: form.get('name'),
        steps: order.map(approverType => ({ approverType, name: approverType === 'HR_ADMIN' ? hrName : managerName })),
      }, { headers: headersFor(token) })
      onSaved('Workflow version created.')
    } catch (error) {
      setProblem(errorMessage(error))
    } finally {
      setBusy(false)
    }
  }

  async function activate() {
    if (!version) return
    setBusy(true); setProblem('')
    try {
      await api.patch(API + '/' + version.workflow.id + '/activate', {
        expectedActiveId: active?.workflow.id ?? null,
      }, { headers: headersFor(token) })
      onSaved('Version ' + version.workflow.version + ' is now active for new leave requests.')
    } catch (error) {
      setProblem(errorMessage(error))
    } finally {
      setBusy(false)
    }
  }

  return <dialog ref={element => { if (element && !element.open) element.showModal() }} aria-labelledby="workflow-dialog-title"
    onCancel={event => { event.preventDefault(); if (!busy) onClose() }}>
    <h2 id="workflow-dialog-title">{isNew ? 'New workflow version' : version ? 'Version ' + version.workflow.version : 'Workflow version'}</h2>
    {problem && <p className="error" role="alert">{problem}</p>}
    {isNew ? <form onSubmit={save}>
      <label>Workflow name<input name="name" maxLength={150} required autoFocus /></label>
      <label>Approval steps<select value={withManager ? 'both' : 'hr'} onChange={event => setWithManager(event.target.value === 'both')}>
        <option value="both">Direct manager and HR</option><option value="hr">HR only</option>
      </select></label>
      {withManager && <label>First approver<select value={hrFirst ? 'hr' : 'manager'} onChange={event => setHrFirst(event.target.value === 'hr')}>
        <option value="manager">Direct manager</option><option value="hr">HR administrator</option>
      </select></label>}
      {order.map((role, index) => <label key={role}>Step {index + 1} name · {labels[role]}
        <input value={role === 'HR_ADMIN' ? hrName : managerName} maxLength={150} required
          onChange={event => (role === 'HR_ADMIN' ? setHrName : setManagerName)(event.target.value)} />
      </label>)}
      {withManager && <p className="dialog-context">Requests from employees without an eligible manager go directly to HR.</p>}
      <div className="dialog-actions">
        <button type="button" disabled={busy} onClick={onClose}>Cancel</button>
        <button className="primary" disabled={busy}>{busy ? 'Saving…' : 'Create version'}</button>
      </div>
    </form> : <>
      {version ? <div className="workflow-detail">
        <p><strong>{version.workflow.name}</strong> · {version.workflow.active ? 'Active' : 'Inactive'}</p>
        <Steps steps={version.steps} />
        {confirm && <p className="dialog-context">New leave requests will use this version. Existing requests keep their approval steps.</p>}
      </div> : !problem && <p role="status">Loading version…</p>}
      <div className="dialog-actions">
        <button disabled={busy} onClick={onClose}>Close</button>
        {version && !version.workflow.active && <button className="primary" disabled={busy}
          onClick={() => { if (confirm) void activate(); else setConfirm(true) }}>
          {busy ? 'Activating…' : confirm ? 'Confirm activation' : 'Activate version'}
        </button>}
      </div>
    </>}
  </dialog>
}