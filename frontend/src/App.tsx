import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { isAxiosError } from 'axios'
import api from './api/axios'
import Leave from './Leave'
import Workflows from './Workflows'
import Imports from './Imports'
import Dashboard from './Dashboard'
import { Departments, Employees } from './Directory'
import { Accounts, Reporting } from './ReportingAccounts'
import type { DashboardDestination } from './Dashboard'

type Session = { accessToken: string; username: string; roles: string[]; employeeId: number; userId: number }
type Workspace = DashboardDestination | 'dashboard' | 'employees' | 'departments' | 'reporting' | 'accounts'
type Position = {
  id: number; positionCode: string; title: string; departmentId: number; departmentName: string
  reportingPositionId: number | null; reportingPositionTitle: string | null
  description: string | null; active: boolean; vacant: boolean; assignedEmployeeName: string | null
}
type Assignment = { id: number; employeeName: string; positionTitle: string; startDate: string; endDate: string | null }
type Department = { id: number; departmentName: string; active: boolean }
type Employee = { id: number; firstName: string; lastName: string; employeeId: string }
type Page<T> = { content: T[]; totalElements: number; totalPages: number }
type Response<T> = { data: T }
type Mode = 'create' | 'edit' | 'assign' | 'end' | 'history' | 'mine' | 'activate' | 'deactivate'
type Dialog = { mode: Mode; position?: Position }

const dateToday = () => new Intl.DateTimeFormat('en-CA', {
  year: 'numeric', month: '2-digit', day: '2-digit',
}).format(new Date())

function errorMessage(error: unknown) {
  if (isAxiosError<{ message?: string }>(error)) {
    return error.response?.data?.message || (error.response?.status === 401
      ? 'Sign in again to continue.' : error.response ? 'The request could not be completed.' : 'Unable to reach the workforce server.')
  }
  return 'The request could not be completed.'
}

function App() {
  const [session, setSession] = useState<Session | null>(null)
  const [workspace, setWorkspace] = useState<Workspace>('dashboard')
  const [signInError, setSignInError] = useState('')
  const [signingIn, setSigningIn] = useState(false)
  const admin = session?.roles.includes('ROLE_HR_ADMIN') ?? false
  const manager = session?.roles.includes('ROLE_MANAGER') ?? false

  async function signIn(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    setSigningIn(true)
    setSignInError('')
    try {
      const response = await api.post<Session>('/auth/login', {
        username: form.get('username'), password: form.get('password'),
      })
      setWorkspace('dashboard')
      setSession(response.data)
    } catch (error) {
      setSignInError(errorMessage(error))
    } finally {
      setSigningIn(false)
    }
  }

  return (
    <>
      <header className="topbar">
        <div className="brand"><span className="brand-icon" aria-hidden="true">W</span> Workforce</div>
        {session && <div className="account"><span>{session.username}</span><button onClick={() => setSession(null)}>Sign out</button></div>}
      </header>
      {session && <nav className="workspace-nav" aria-label="Workforce modules">
        <button aria-pressed={workspace === 'dashboard'} onClick={() => setWorkspace('dashboard')}>Dashboard</button>
        <button aria-pressed={workspace === 'employees'} onClick={() => setWorkspace('employees')}>Employees</button>
        <button aria-pressed={workspace === 'departments'} onClick={() => setWorkspace('departments')}>Departments</button>
        <button aria-pressed={workspace === 'positions'} onClick={() => setWorkspace('positions')}>Positions</button>
        <button aria-pressed={workspace === 'reporting'} onClick={() => setWorkspace('reporting')}>Reporting</button>
        <button aria-pressed={workspace === 'leave' || workspace === 'inbox'} onClick={() => setWorkspace('leave')}>Leave</button>
        {admin && <>
          <button aria-pressed={workspace === 'accounts'} onClick={() => setWorkspace('accounts')}>User accounts</button>
          <button aria-pressed={workspace === 'workflows'} onClick={() => setWorkspace('workflows')}>Workflows</button>
          <button aria-pressed={workspace === 'imports'} onClick={() => setWorkspace('imports')}>Imports</button>
        </>}
      </nav>}
      {session && admin && workspace === 'workflows' &&
        <Workflows token={session.accessToken} />}
      {session && admin && workspace === 'imports' && <Imports token={session.accessToken} />}
      {session && workspace === 'dashboard' && <Dashboard token={session.accessToken} onNavigate={setWorkspace} />}
      {session && (workspace === 'leave' || workspace === 'inbox') &&
        <Leave key={workspace} token={session.accessToken} roles={session.roles} initialTab={workspace === 'inbox' ? 'inbox' : 'requests'} />}
      {session && workspace === 'positions' && <Positions session={session} />}
      {session && workspace === 'employees' && <Employees token={session.accessToken} admin={admin} employeeId={session.employeeId} />}
      {session && workspace === 'departments' && <Departments token={session.accessToken} admin={admin} />}
      {session && workspace === 'reporting' && <Reporting token={session.accessToken} admin={admin} manager={manager} />}
      {session && admin && workspace === 'accounts' && <Accounts token={session.accessToken} userId={session.userId} onSessionReset={() => setSession(null)} />}
      {!session && <main className="login">
          <h1>Workforce management</h1>
          <p>Sign in to access your workforce workspace.</p>
          <form onSubmit={signIn}>
            <label>Username<input name="username" autoComplete="username" required /></label>
            <label>Password<input name="password" type="password" autoComplete="current-password" required /></label>
            {signInError && <p className="error" role="alert">{signInError}</p>}
            <button className="primary" disabled={signingIn}>{signingIn ? 'Signing in…' : 'Sign in'}</button>
          </form>
        </main>}
    </>
  )
}

function Positions({ session }: { session: Session }) {
  const admin = session.roles.includes('ROLE_HR_ADMIN')
  const [query, setQuery] = useState('')
  const [department, setDepartment] = useState('')
  const [status, setStatus] = useState('')
  const [page, setPage] = useState(0)
  const [data, setData] = useState<Page<Position> | null>(null)
  const [departments, setDepartments] = useState<Department[]>([])
  const [loading, setLoading] = useState(true)
  const [problem, setProblem] = useState('')
  const [notice, setNotice] = useState('')
  const [refresh, setRefresh] = useState(0)
  const [dialog, setDialog] = useState<Dialog | null>(null)
  const headers = { Authorization: 'Bearer ' + session.accessToken }

  useEffect(() => {
    if (!admin) return
    const controller = new AbortController()
    collect<Department>('/departments', {}, session.accessToken, controller.signal).then(setDepartments).catch(error => {
      if (!controller.signal.aborted) setProblem(errorMessage(error))
    })
    return () => controller.abort()
  }, [admin, session.accessToken])

  useEffect(() => {
    const controller = new AbortController()
    const timer = window.setTimeout(() => {
      setLoading(true)
      setProblem('')
      api.get<Response<Page<Position>>>('/positions', {
        headers: { Authorization: 'Bearer ' + session.accessToken }, signal: controller.signal,
        params: {
          search: query, departmentId: department || undefined, page,
          active: status === 'inactive' ? false : status === 'active' || status === 'vacant' || status === 'filled' ? true : undefined,
          vacant: status === 'vacant' ? true : status === 'filled' ? false : undefined,
        },
      }).then(response => {
        if (controller.signal.aborted) return
        setData(response.data.data)
        if (page >= response.data.data.totalPages && page > 0) setPage(Math.max(0, response.data.data.totalPages - 1))
      }).catch(error => {
        if (!controller.signal.aborted) { setData(null); setProblem(errorMessage(error)) }
      }).finally(() => { if (!controller.signal.aborted) setLoading(false) })
    }, 180)
    return () => { window.clearTimeout(timer); controller.abort() }
  }, [query, department, status, page, refresh, session.accessToken])

  return (
    <main className="workspace">
      <div className="heading">
        <div><h1>Positions</h1><p>Manage roles, vacancies, and assignment history.</p></div>
        <div className="actions">
          <button onClick={() => setDialog({ mode: 'mine' })}>My assignment history</button>
          {admin && <button className="primary" onClick={() => setDialog({ mode: 'create' })}>+ New position</button>}
        </div>
      </div>
      <section className="panel" aria-label="Position directory">
        <div className="filters">
          <label>Search<input placeholder="Position title or code" value={query} onChange={event => { setQuery(event.target.value); setPage(0) }} /></label>
          {admin && <label>Department<select value={department} onChange={event => { setDepartment(event.target.value); setPage(0) }}>
            <option value="">All departments</option>
            {departments.map(item => <option key={item.id} value={item.id}>{item.departmentName}</option>)}
          </select></label>}
          <label>Status<select value={status} onChange={event => { setStatus(event.target.value); setPage(0) }}>
            <option value="">All statuses</option><option value="active">Active</option><option value="inactive">Inactive</option>
            {admin && <><option value="vacant">Vacant</option><option value="filled">Filled</option></>}
          </select></label>
        </div>
        {notice && <p className="notice" role="status">{notice}</p>}
        {problem && <div className="error" role="alert">{problem} <button onClick={() => setRefresh(value => value + 1)}>Retry</button></div>}
        <div className="table-scroll" aria-busy={loading}>
          <table>
            <thead><tr><th>Position</th><th>Department</th><th>Reports to</th><th>Status</th><th>Assigned to</th><th>Actions</th></tr></thead>
            <tbody>
              {data?.content.map(item => {
                const state = !item.active ? 'Inactive' : item.vacant ? 'Vacant' : 'Filled'
                return <tr key={item.id}>
                  <td><strong>{item.title}</strong><small>{item.positionCode}</small></td>
                  <td>{item.departmentName}</td><td>{item.reportingPositionTitle || '—'}</td>
                  <td><span className={'status ' + state.toLowerCase()}>{state}</span></td>
                  <td>{item.assignedEmployeeName || '—'}</td>
                  <td><div className="actions">
                    <button onClick={() => setDialog({ mode: 'history', position: item })}>History</button>
                    {admin && <>
                      <button onClick={() => setDialog({ mode: 'edit', position: item })}>Edit</button>
                      {item.active && <button onClick={() => setDialog({ mode: item.vacant ? 'assign' : 'end', position: item })}>
                        {item.vacant ? 'Assign' : 'End assignment'}</button>}
                      {(item.vacant || !item.active) && <button onClick={() => setDialog({ mode: item.active ? 'deactivate' : 'activate', position: item })}>
                        {item.active ? 'Deactivate' : 'Activate'}</button>}
                    </>}
                  </div></td>
                </tr>
              })}
              {!data?.content.length && <tr><td className="empty" colSpan={6}>{loading ? 'Loading positions…' : problem ? 'Positions unavailable.' : 'No positions match your filters.'}</td></tr>}
            </tbody>
          </table>
        </div>
        <div className="pagination">
          <span>{data?.totalElements ?? 0} positions · Page {page + 1} of {Math.max(1, data?.totalPages ?? 1)}</span>
          <div className="actions">
            <button disabled={!page || loading} onClick={() => setPage(page - 1)}>Previous</button>
            <button disabled={loading || page + 1 >= (data?.totalPages ?? 0)} onClick={() => setPage(page + 1)}>Next</button>
          </div>
        </div>
      </section>
      {dialog && <PositionDialog dialog={dialog} departments={departments} session={session} headers={headers}
        onClose={() => setDialog(null)} onSaved={message => {
          setDialog(null); setNotice(message); setRefresh(value => value + 1)
        }} />}
    </main>
  )
}

async function collect<T>(path: string, params: object, token: string, signal: AbortSignal) {
  const items: T[] = []
  let page = 0
  do {
    const response = await api.get<Response<Page<T>>>(path, {
      headers: { Authorization: 'Bearer ' + token }, signal, params: { ...params, page, size: 100 },
    })
    items.push(...response.data.data.content)
    page += 1
    if (page >= response.data.data.totalPages) return items
  } while (!signal.aborted)
  return items
}

const titles: Record<Mode, string> = {
  create: 'New position', edit: 'Edit position', assign: 'Assign employee', end: 'End assignment',
  history: 'Position history', mine: 'My assignment history', activate: 'Activate position', deactivate: 'Deactivate position',
}

function PositionDialog({ dialog, departments, session, headers, onClose, onSaved }: {
  dialog: Dialog; departments: Department[]; session: Session; headers: { Authorization: string }
  onClose: () => void; onSaved: (message: string) => void
}) {
  const { mode, position } = dialog
  const [employees, setEmployees] = useState<Employee[]>([])
  const [parents, setParents] = useState<Position[]>([])
  const [history, setHistory] = useState<Assignment[] | null>(null)
  const [problem, setProblem] = useState('')
  const [saving, setSaving] = useState(false)
  const historyMode = mode === 'history' || mode === 'mine'

  useEffect(() => {
    const controller = new AbortController()
    const handleError = (error: unknown) => { if (!controller.signal.aborted) setProblem(errorMessage(error)) }
    if (mode === 'assign') {
      collect<Employee>('/employees', { departmentId: position?.departmentId, status: 'ACTIVE' }, session.accessToken, controller.signal)
        .then(setEmployees).catch(handleError)
    } else if (mode === 'create' || mode === 'edit') {
      collect<Position>('/positions', { active: true }, session.accessToken, controller.signal).then(setParents).catch(handleError)
    } else if (historyMode) {
      const path = mode === 'mine' ? '/positions/employees/' + session.employeeId : '/positions/' + position?.id
      api.get<Response<Assignment[]>>(path + '/history', {
        headers: { Authorization: 'Bearer ' + session.accessToken }, signal: controller.signal,
      }).then(response => setHistory(response.data.data)).catch(handleError)
    }
    return () => controller.abort()
  }, [historyMode, mode, position, session.accessToken, session.employeeId])

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const path = '/positions/' + position?.id
    setSaving(true)
    setProblem('')
    try {
      if (mode === 'create' || mode === 'edit') {
        const body = {
          title: form.get('title'), description: form.get('description') || null,
          departmentId: Number(form.get('departmentId')), reportingPositionId: Number(form.get('reportingPositionId')) || null,
        }
        if (mode === 'create') await api.post('/positions', { ...body, positionCode: form.get('positionCode') }, { headers })
        else await api.put(path, body, { headers })
      } else if (mode === 'assign') {
        await api.post(path + '/assign', { employeeId: Number(form.get('employeeId')), startDate: form.get('date') }, { headers })
      } else if (mode === 'end') {
        await api.patch(path + '/end-assignment', { endDate: form.get('date') }, { headers })
      } else if (mode === 'activate') {
        await api.patch(path + '/activate', null, { headers })
      } else if (mode === 'deactivate') {
        await api.delete(path, { headers })
      }
      const messages = { create: 'Position created.', edit: 'Position updated.', assign: 'Employee assigned.',
        end: 'Assignment ended.', activate: 'Position activated.', deactivate: 'Position deactivated.', history: '', mine: '' }
      onSaved(messages[mode])
    } catch (error) {
      setProblem(errorMessage(error))
    } finally {
      setSaving(false)
    }
  }

  return <dialog ref={element => { if (element && !element.open) element.showModal() }} aria-labelledby="dialog-title"
    onCancel={event => { event.preventDefault(); if (!saving) onClose() }}>
    <h2 id="dialog-title">{titles[mode]}</h2>
    {position && <p className="dialog-context">{position.title} · {position.positionCode}</p>}
    {problem && <p className="error" role="alert">{problem}</p>}
    {historyMode ? <>
      {history?.length ? <ul className="history">{history.map(row => <li key={row.id}>
        <strong>{mode === 'mine' ? row.positionTitle : row.employeeName}</strong>
        <span>{row.startDate} to {row.endDate || 'Present'}</span>
      </li>)}</ul> : !problem && <p>{history ? 'No assignments yet.' : 'Loading history…'}</p>}
      <div className="dialog-actions"><button onClick={onClose}>Close</button></div>
    </> : <form onSubmit={save}>
      {(mode === 'create' || mode === 'edit') && <>
        {mode === 'create' && <label>Position code<input name="positionCode" maxLength={30} pattern="[A-Za-z0-9_\x2D]+" required /></label>}
        <label>Title<input name="title" defaultValue={position?.title} maxLength={150} required /></label>
        <label>Department<select name="departmentId" defaultValue={position?.departmentId ?? ''} required>
          <option value="">Select department</option>
          {position && !departments.some(item => item.id === position.departmentId && item.active) &&
            <option value={position.departmentId}>{position.departmentName}</option>}
          {departments.filter(item => item.active).map(item => <option key={item.id} value={item.id}>{item.departmentName}</option>)}
        </select></label>
        <label>Reports to<select name="reportingPositionId" defaultValue={position?.reportingPositionId ?? ''}>
          <option value="">None</option>
          {position?.reportingPositionId && !parents.some(item => item.id === position.reportingPositionId) &&
            <option value={position.reportingPositionId}>{position.reportingPositionTitle}</option>}
          {parents.filter(item => item.id !== position?.id).map(item =>
            <option key={item.id} value={item.id}>{item.title} · {item.positionCode}</option>)}
        </select></label>
        <label>Description<textarea name="description" defaultValue={position?.description ?? ''} maxLength={2000} rows={3} /></label>
      </>}
      {mode === 'assign' && <label>Employee<select name="employeeId" required defaultValue="">
        <option value="">Select employee</option>
        {employees.map(item => <option key={item.id} value={item.id}>{item.firstName} {item.lastName} · {item.employeeId}</option>)}
      </select></label>}
      {(mode === 'assign' || mode === 'end') && <label>{mode === 'assign' ? 'Start date' : 'End date'}
        <input name="date" type="date" defaultValue={dateToday()} max={dateToday()} required /></label>}
      {mode === 'assign' && <p>If the employee already holds a position, that assignment ends on the selected start date.</p>}
      {mode === 'deactivate' && <p>This position will be removed from the active vacancy list.</p>}
      {mode === 'activate' && <p>This position will be available for assignment.</p>}
      <div className="dialog-actions">
        <button type="button" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="primary" disabled={saving}>{saving ? 'Saving…'
          : mode === 'create' || mode === 'edit' ? 'Save position' : titles[mode]}</button>
      </div>
    </form>}
  </dialog>
}

export default App
