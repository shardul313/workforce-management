import { useState } from 'react'
import api from './api/axios'
import { Dialog, DialogForm, Pager, Problem } from './DirectoryUi'
import { auth, displayDate, id, pageUrl, text, useRead } from './directoryData'
import type { Page } from './directoryData'
import type { Employee } from './Directory'

type Report = Pick<Employee, 'id' | 'employeeId' | 'firstName' | 'lastName' | 'departmentName' | 'positionTitle' | 'employmentStatus'>
type ReportNode = Report & { children: ReportNode[] }
type Role = 'HR_ADMIN' | 'MANAGER' | 'EMPLOYEE'
type Account = { id: number; employeeName: string; employeeCode: string; username: string; enabled: boolean; roles: Role[]; lastLoginAt?: string }
type AccountAction = { mode: 'new' | 'roles' | 'password' | 'enable' | 'disable'; item?: Account }

const roleNames: Record<Role, string> = { HR_ADMIN: 'HR admin', MANAGER: 'Manager', EMPLOYEE: 'Employee' }
const roles: Role[] = ['HR_ADMIN', 'MANAGER', 'EMPLOYEE']
const fullName = (person: Report) => person.firstName + ' ' + person.lastName
const userPath = '/admin/users'

export function Reporting({ token, admin, manager }: { token: string; admin: boolean; manager: boolean }) {
  const [view, setView] = useState<'org' | 'team' | 'chain'>(admin ? 'org' : manager ? 'team' : 'chain')
  const [revision, setRevision] = useState(0)
  const [selected, setSelected] = useState<Report | null>(null)
  const [notice, setNotice] = useState('')
  const org = useRead<ReportNode[]>(token, view === 'org' ? '/reporting/organization-tree' : null, revision)
  const team = useRead<ReportNode>(token, view === 'team' ? '/reporting/my-team' : null, revision)
  const chain = useRead<Report[]>(token, view === 'chain' ? '/reporting/my-chain' : null, revision)
  const problem = org.problem || team.problem || chain.problem
  const loading = org.loading || team.loading || chain.loading
  const nodes = org.data ?? (team.data ? [team.data] : [])

  return <main className="workspace">
    <div className="heading"><div><h1>Reporting</h1><p>Explore reporting relationships and your management chain.</p></div>
      <button onClick={() => setRevision(value => value + 1)} disabled={loading}>Refresh</button></div>
    <nav className="leave-tabs" aria-label="Reporting views">
      {admin && <button aria-pressed={view === 'org'} onClick={() => setView('org')}>Organization</button>}
      {(admin || manager) && <button aria-pressed={view === 'team'} onClick={() => setView('team')}>My team</button>}
      <button aria-pressed={view === 'chain'} onClick={() => setView('chain')}>My reporting chain</button>
    </nav>
    {notice && <p className="notice" role="status">{notice}</p>}
    <section className="panel directory-content" aria-label="Reporting hierarchy" aria-busy={loading}>
      <Problem text={problem} />
      {loading && <p role="status">Loading reporting relationships…</p>}
      {chain.data && (chain.data.length > 0 ? <ol className="directory-chain">{chain.data.map(person =>
        <li key={person.id}><strong>{fullName(person)}</strong><small>{person.positionTitle || person.departmentName}</small></li>)}</ol>
        : <p>No managers in your reporting chain.</p>)}
      {nodes.length > 0 && <ReportingTree nodes={nodes} onEdit={admin ? setSelected : undefined} />}
      {org.data?.length === 0 && <p>No reporting relationships found.</p>}
    </section>
    {selected && <ManagerDialog token={token} person={selected} onClose={() => setSelected(null)}
      onSaved={() => { setSelected(null); setNotice('Reporting manager updated.'); setRevision(value => value + 1) }} />}
  </main>
}

function ReportingTree({ nodes, onEdit }: { nodes: ReportNode[]; onEdit?: (person: Report) => void }) {
  return <ul className="directory-tree">{nodes.map(node => <li key={node.id}>
    <div className="directory-node"><div><strong>{fullName(node)}</strong>
      <small>{[node.employeeId, node.departmentName, node.positionTitle, node.employmentStatus === 'INACTIVE' ? 'Inactive' : ''].filter(Boolean).join(' · ')}</small>
    </div>{onEdit && node.employmentStatus === 'ACTIVE' && <button onClick={() => onEdit(node)}>Change manager</button>}</div>
    {node.children.length > 0 && <ReportingTree nodes={node.children} onEdit={onEdit} />}
  </li>)}</ul>
}

function ManagerDialog({ token, person, onClose, onSaved }: { token: string; person: Report; onClose: () => void; onSaved: () => void }) {
  const current = useRead<Employee>(token, '/employees/' + person.id)
  const candidates = useRead<Report[]>(token, '/reporting/eligible-managers/' + person.id)
  const problem = current.problem || candidates.problem
  const employee = current.data
  if (!employee || !candidates.data) return <Dialog title="Change manager" onClose={onClose}>
    <Problem text={problem} />{!problem && <p role="status">Loading eligible managers…</p>}
    <div className="dialog-actions"><button onClick={onClose}>Close</button></div>
  </Dialog>
  return <DialogForm title="Change manager" onClose={onClose} onSaved={onSaved}
    onSave={form => api.patch('/reporting/employees/' + person.id + '/manager', {
      managerId: id(form, 'manager'), version: employee.version,
    }, { headers: auth(token) })}>
    <p><strong>{fullName(person)}</strong></p>
    <label>Reporting manager<select name="manager" required
      defaultValue={employee.managerId ? candidates.data.some(item => item.id === employee.managerId) ? employee.managerId : '' : 'none'}>
      <option value="" disabled>Choose a manager or clear the assignment</option>
      <option value="none">No manager</option>
      {candidates.data.map(candidate => <option key={candidate.id} value={candidate.id}>{fullName(candidate)} · {candidate.employeeId}</option>)}
    </select></label>
  </DialogForm>
}

export function Accounts({ token, userId, onSessionReset }: { token: string; userId: number; onSessionReset: () => void }) {
  const [search, setSearch] = useState('')
  const [role, setRole] = useState('')
  const [enabled, setEnabled] = useState('')
  const [page, setPage] = useState(0)
  const [revision, setRevision] = useState(0)
  const [action, setAction] = useState<AccountAction | null>(null)
  const [notice, setNotice] = useState('')
  const list = useRead<Page<Account>>(token, pageUrl(userPath, page, { search, role, enabled }), revision)

  return <main className="workspace">
    <div className="heading"><div><h1>User accounts</h1><p>Manage employee sign-in and access roles.</p></div>
      <button className="primary" onClick={() => setAction({ mode: 'new' })}>New account</button></div>
    {notice && <p className="notice" role="status">{notice}</p>}
    <section className="panel" aria-label="User account directory">
      <div className="filters">
        <label>Search<input placeholder="Username, employee name, or code" value={search} onChange={event => { setSearch(event.target.value); setPage(0) }} /></label>
        <label>Role<select value={role} onChange={event => { setRole(event.target.value); setPage(0) }}>
          <option value="">All roles</option>{roles.map(item => <option key={item} value={item}>{roleNames[item]}</option>)}
        </select></label>
        <label>Status<select value={enabled} onChange={event => { setEnabled(event.target.value); setPage(0) }}>
          <option value="">All statuses</option><option value="true">Enabled</option><option value="false">Disabled</option>
        </select></label>
      </div>
      <Problem text={list.problem} />
      <div className="table-scroll" aria-busy={list.loading}><table>
        <thead><tr><th>Username</th><th>Employee</th><th>Roles</th><th>Status</th><th>Last sign-in</th><th>Actions</th></tr></thead>
        <tbody>{list.data?.content.map(item => <tr key={item.id}>
          <td><strong>{item.username}</strong></td><td>{item.employeeName}<small>{item.employeeCode}</small></td>
          <td>{item.roles.map(itemRole => roleNames[itemRole]).join(', ') || '—'}</td>
          <td><span className={'status ' + (item.enabled ? 'filled' : 'inactive')}>{item.enabled ? 'Enabled' : 'Disabled'}</span></td>
          <td>{displayDate(item.lastLoginAt)}</td><td><div className="actions">
            <button onClick={() => setAction({ mode: 'roles', item })}>Edit roles</button>
            <button onClick={() => setAction({ mode: 'password', item })}>Reset password</button>
            {item.id !== userId && <button onClick={() => setAction({ mode: item.enabled ? 'disable' : 'enable', item })}>
              {item.enabled ? 'Disable' : 'Enable'}</button>}
          </div></td>
        </tr>)}
        {!list.data?.content.length && <tr><td className="empty" colSpan={6}>
          {list.loading ? 'Loading accounts…' : list.problem ? 'Accounts unavailable.' : 'No accounts match your filters.'}
        </td></tr>}</tbody>
      </table></div>
      {list.problem && <div className="pagination"><button onClick={() => setRevision(value => value + 1)}>Retry</button></div>}
      <Pager page={page} pages={list.data?.totalPages ?? 0} onPage={setPage} />
    </section>
    {action && <AccountDialog token={token} action={action} userId={userId} onClose={() => setAction(null)}
      onSaved={() => {
        if (action.mode === 'password' && action.item?.id === userId) { onSessionReset(); return }
        setNotice(action.mode === 'password' ? 'Password reset. Existing sessions for this account were revoked.' : 'Account changes saved.')
        setAction(null); setPage(0); setRevision(value => value + 1)
      }} />}
  </main>
}

function AccountDialog({ token, action, userId, onClose, onSaved }: {
  token: string; action: AccountAction; userId: number; onClose: () => void; onSaved: () => void
}) {
  const { mode, item } = action
  const headers = auth(token)
  const titles = { new: 'New user account', roles: 'Edit roles', password: 'Reset password', enable: 'Enable account', disable: 'Disable account' }
  const selectedRoles = item?.roles ?? ['EMPLOYEE']
  return <DialogForm title={titles[mode]} label={mode === 'new' ? 'Create account' : mode === 'roles' ? 'Save roles' : titles[mode]}
    onClose={onClose} onSaved={onSaved} onSave={async form => {
      const values = form.getAll('roles').map(String)
      if (mode === 'roles' && item?.id === userId) values.push('HR_ADMIN')
      if ((mode === 'roles' || mode === 'new') && !values.length) throw new ErrorWithRole()
      if (mode === 'new') return api.post(userPath, {
        employeeId: id(form, 'employee'), username: text(form, 'username').trim(), password: text(form, 'password'), roles: values,
      }, { headers })
      if (mode === 'roles') return api.put(userPath + '/' + item?.id + '/roles', { roles: values }, { headers })
      return api.patch(userPath + '/' + item?.id + '/' + (mode === 'password' ? 'reset-password' : mode),
        mode === 'password' ? { password: text(form, 'password') } : null, { headers })
    }}>
    {item && <p><strong>{item.username}</strong> · {item.employeeName}</p>}
    {mode === 'new' && <>
      <EmployeePicker token={token} />
      <label>Username<input name="username" autoComplete="off" maxLength={100} pattern="[A-Za-z0-9._\x2D]+" required /></label>
    </>}
    {(mode === 'new' || mode === 'password') && <label>{mode === 'new' ? 'Initial password' : 'New password'}
      <input name="password" type="password" autoComplete="new-password" minLength={8} maxLength={72} required />
    </label>}
    {(mode === 'new' || mode === 'roles') && <fieldset className="directory-role-options">
      <legend>Roles</legend>{roles.map(role => <label key={role} className="directory-check">
        <input type="checkbox" name="roles" value={role} defaultChecked={selectedRoles.includes(role)}
          disabled={item?.id === userId && role === 'HR_ADMIN'} />{roleNames[role]}
      </label>)}
    </fieldset>}
    {mode === 'disable' && <p>This account will lose access and its current sessions will be revoked.</p>}
    {mode === 'password' && <p>Resetting the password revokes current sessions for this account.</p>}
  </DialogForm>
}

class ErrorWithRole extends Error {
  constructor() { super('Select at least one role.') }
}

function EmployeePicker({ token }: { token: string }) {
  const [search, setSearch] = useState('')
  const [selected, setSelected] = useState<Employee | null>(null)
  const matches = useRead<Page<Employee>>(token, search.trim() ? pageUrl('/employees', 0, { search, status: 'ACTIVE' }) : null)
  const items = matches.data?.content ?? []
  return <>
    <label>Find an active employee<input value={search} placeholder="Search by name or employee code" onChange={event => setSearch(event.target.value)} /></label>
    <Problem text={matches.problem} />
    <label>Employee<select name="employee" required value={selected?.id ?? ''} onChange={event =>
      setSelected(items.find(person => person.id === Number(event.target.value)) ?? null)}>
      <option value="">{matches.loading ? 'Searching…' : search ? 'Select an employee' : 'Search for an employee first'}</option>
      {selected && !items.some(person => person.id === selected.id) && <option value={selected.id}>{fullName(selected)} · {selected.employeeId}</option>}
      {items.map(person => <option key={person.id} value={person.id}>{fullName(person)} · {person.employeeId}</option>)}
    </select></label>
    {matches.data?.content.length === 0 && <small>No active employees match that search.</small>}
  </>
}