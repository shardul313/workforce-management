import { useEffect, useState } from 'react'
import api from './api/axios'
import { Dialog, DialogForm, Pager, Problem } from './DirectoryUi'
import { auth, displayDate, errorText, id, optional, pageUrl, readAll, text, useRead } from './directoryData'
import type { Page } from './directoryData'

export type Employee = {
  id: number; employeeId: string; firstName: string; lastName: string; email?: string; phoneNumber?: string; address?: string
  dateOfJoining: string; departmentId: number; departmentName: string; positionId?: number; positionTitle?: string
  managerId?: number; managerName?: string; employmentStatus: 'ACTIVE' | 'INACTIVE'; version: number
}
type Department = {
  id: number; departmentCode: string; departmentName: string; description?: string
  parentDepartmentId?: number; parentDepartmentName?: string; active: boolean
}
type DepartmentNode = Pick<Department, 'id' | 'departmentCode' | 'departmentName' | 'active'> & { children: DepartmentNode[] }
type EmployeeAction = { mode: 'new' | 'view' | 'edit' | 'deactivate' | 'profile'; item?: Employee }
type DepartmentAction = { mode: 'new' | 'view' | 'edit' | 'activate' | 'deactivate'; item?: Department }

function useDepartments(token: string, enabled: boolean) {
  const [options, setOptions] = useState<Department[] | null>(null)
  const [problem, setProblem] = useState('')
  useEffect(() => {
    if (!enabled) return
    const controller = new AbortController()
    readAll<Department>(token, '/departments', controller.signal, { active: true })
      .then(items => { if (!controller.signal.aborted) setOptions(items) })
      .catch(error => { if (!controller.signal.aborted) setProblem(errorText(error)) })
    return () => controller.abort()
  }, [enabled, token])
  return { options, problem }
}

export function Employees({ token, admin, employeeId }: { token: string; admin: boolean; employeeId: number }) {
  const [search, setSearch] = useState('')
  const [status, setStatus] = useState('')
  const [page, setPage] = useState(0)
  const [modal, setModal] = useState<EmployeeAction | null>(null)
  const [revision, setRevision] = useState(0)
  const [notice, setNotice] = useState('')
  const list = useRead<Page<Employee>>(token, pageUrl('/employees', page, { search, status }), revision)

  function saved() {
    setNotice(modal?.mode === 'new' ? 'Employee created.' : modal?.mode === 'deactivate' ? 'Employee deactivated.' : 'Employee updated.')
    setModal(null); setPage(0); setRevision(value => value + 1)
  }

  return <main className="workspace">
    <div className="heading"><div><h1>Employees</h1><p>Find employee records and manage your profile.</p></div><div className="actions">
      <button onClick={() => setModal({ mode: 'profile' })}>My profile</button>
      {admin && <button className="primary" onClick={() => setModal({ mode: 'new' })}>New employee</button>}
    </div></div>
    {notice && <p className="notice" role="status">{notice}</p>}
    <section className="panel" aria-label="Employee directory">
      <div className="filters">
        <label>Search<input placeholder="Name, employee code, or email" value={search} onChange={event => { setSearch(event.target.value); setPage(0) }} /></label>
        <label>Status<select value={status} onChange={event => { setStatus(event.target.value); setPage(0) }}>
          <option value="">All statuses</option><option value="ACTIVE">Active</option><option value="INACTIVE">Inactive</option>
        </select></label>
      </div>
      <Problem text={list.problem} />
      <div className="table-scroll" aria-busy={list.loading}><table>
        <thead><tr><th>Employee</th><th>Department</th><th>Position</th><th>Manager</th><th>Status</th><th>Actions</th></tr></thead>
        <tbody>{list.data?.content.map(item => <tr key={item.id}>
          <td><strong>{item.firstName} {item.lastName}</strong><small>{item.employeeId}</small></td>
          <td>{item.departmentName}</td><td>{item.positionTitle || '—'}</td><td>{item.managerName || '—'}</td>
          <td><span className={'status ' + (item.employmentStatus === 'ACTIVE' ? 'filled' : 'inactive')}>{item.employmentStatus === 'ACTIVE' ? 'Active' : 'Inactive'}</span></td>
          <td><div className="actions">
            <button onClick={() => setModal({ mode: 'view', item })}>View</button>
            {admin && item.employmentStatus === 'ACTIVE' && <button onClick={() => setModal({ mode: 'edit', item })}>Edit</button>}
            {admin && item.id !== employeeId && item.employmentStatus === 'ACTIVE' &&
              <button onClick={() => setModal({ mode: 'deactivate', item })}>Deactivate</button>}
          </div></td>
        </tr>)}
        {!list.data?.content.length && <tr><td className="empty" colSpan={6}>
          {list.loading ? 'Loading employees…' : list.problem ? 'Employees unavailable.' : 'No employees match your filters.'}
        </td></tr>}</tbody>
      </table></div>
      {list.problem && <div className="pagination"><button onClick={() => setRevision(value => value + 1)}>Retry</button></div>}
      <Pager page={page} pages={list.data?.totalPages ?? 0} onPage={setPage} />
    </section>
    {modal && <EmployeeDialog token={token} action={modal} onClose={() => setModal(null)} onSaved={saved} />}
  </main>
}

function EmployeeDialog({ token, action, onClose, onSaved }: { token: string; action: EmployeeAction; onClose: () => void; onSaved: () => void }) {
  const { mode, item } = action
  const headers = auth(token)
  const details = useRead<Employee>(token, mode === 'profile' ? '/employees/me'
    : mode === 'view' || mode === 'edit' ? '/employees/' + item?.id : null)
  const departments = useDepartments(token, mode === 'new' || mode === 'edit')
  const employee = details.data

  if (mode === 'deactivate' && item) return <DialogForm title="Deactivate employee" onClose={onClose} onSaved={onSaved}
    label="Deactivate employee" onSave={() => api.delete('/employees/' + item.id, { headers })}>
    <p>{item.firstName} {item.lastName} will lose system access. Their employee history will be retained.</p>
  </DialogForm>

  if (details.loading || details.problem || departments.problem || ((mode === 'new' || mode === 'edit') && !departments.options)) {
    return <Dialog title="Employee record" onClose={onClose}>
      <Problem text={details.problem || departments.problem} />
      {!details.problem && !departments.problem && <p role="status">Loading employee information…</p>}
      <div className="dialog-actions"><button onClick={onClose}>Close</button></div>
    </Dialog>
  }

  if (mode === 'view' && employee) return <Dialog title={employee.firstName + ' ' + employee.lastName} onClose={onClose}>
    <dl className="directory-details">
      <div><dt>Employee code</dt><dd>{employee.employeeId}</dd></div>
      <div><dt>Department</dt><dd>{employee.departmentName}</dd></div>
      <div><dt>Position</dt><dd>{employee.positionTitle || '—'}</dd></div>
      <div><dt>Manager</dt><dd>{employee.managerName || '—'}</dd></div>
      <div><dt>Joined</dt><dd>{displayDate(employee.dateOfJoining)}</dd></div>
      {employee.email && <div><dt>Email</dt><dd>{employee.email}</dd></div>}
      {employee.phoneNumber && <div><dt>Phone</dt><dd>{employee.phoneNumber}</dd></div>}
      {employee.address && <div><dt>Address</dt><dd>{employee.address}</dd></div>}
    </dl>
    <div className="dialog-actions"><button onClick={onClose}>Close</button></div>
  </Dialog>

  if (mode === 'profile' && employee) return <DialogForm title="My profile" onClose={onClose} onSaved={onSaved}
    onSave={form => api.patch('/employees/me', { phoneNumber: optional(form, 'phoneNumber'), address: optional(form, 'address') }, { headers })}>
    <p><strong>{employee.firstName} {employee.lastName}</strong> · {employee.departmentName}</p>
    <ContactFields employee={employee} />
  </DialogForm>

  return <DialogForm title={mode === 'new' ? 'New employee' : 'Edit employee'} onClose={onClose} onSaved={onSaved}
    label={mode === 'new' ? 'Create employee' : 'Save employee'} onSave={form => {
      const body = {
        firstName: text(form, 'firstName').trim(), lastName: text(form, 'lastName').trim(), email: text(form, 'email').trim(),
        dateOfJoining: text(form, 'dateOfJoining'), departmentId: id(form, 'departmentId'),
        phoneNumber: optional(form, 'phoneNumber'), address: optional(form, 'address'),
      }
      if (mode === 'new') return api.post('/employees', { ...body, employeeId: text(form, 'employeeId'),
        employmentStatus: text(form, 'status'), managerId: null, positionId: null }, { headers })
      return api.put('/employees/' + employee?.id, { ...body, managerId: employee?.managerId ?? null,
        positionId: form.has('endPosition') ? null : employee?.positionId ?? null, version: employee?.version }, { headers })
    }}>
    {mode === 'new' && <label>Employee code<input name="employeeId" pattern="[A-Za-z0-9_\x2D]+" maxLength={30} required /></label>}
    <div className="directory-columns">
      <label>First name<input name="firstName" defaultValue={employee?.firstName} maxLength={100} required /></label>
      <label>Last name<input name="lastName" defaultValue={employee?.lastName} maxLength={100} required /></label>
    </div>
    <label>Email<input name="email" type="email" defaultValue={employee?.email} maxLength={255} required /></label>
    <div className="directory-columns">
      <label>Joining date<input name="dateOfJoining" type="date" defaultValue={employee?.dateOfJoining} required /></label>
      <label>Department<select name="departmentId" defaultValue={employee?.departmentId ?? ''} required>
        <option value="">Select department</option>
        {employee && !departments.options?.some(option => option.id === employee.departmentId) &&
          <option value={employee.departmentId}>{employee.departmentName}</option>}
        {departments.options?.map(option => <option value={option.id} key={option.id}>{option.departmentName}</option>)}
      </select></label>
    </div>
    {mode === 'new' && <label>Employment status<select name="status"><option value="ACTIVE">Active</option><option value="INACTIVE">Inactive</option></select></label>}
    {employee?.positionId && <label className="directory-check"><input type="checkbox" name="endPosition" />End current position assignment</label>}
    <ContactFields employee={employee} />
  </DialogForm>
}

function ContactFields({ employee }: { employee?: Employee | null }) {
  return <>
    <label>Phone<input name="phoneNumber" type="tel" defaultValue={employee?.phoneNumber} maxLength={20} /></label>
    <label>Address<textarea name="address" defaultValue={employee?.address} maxLength={2000} rows={2} /></label>
  </>
}

export function Departments({ token, admin }: { token: string; admin: boolean }) {
  const [search, setSearch] = useState('')
  const [active, setActive] = useState('')
  const [tree, setTree] = useState(false)
  const [page, setPage] = useState(0)
  const [action, setAction] = useState<DepartmentAction | null>(null)
  const [revision, setRevision] = useState(0)
  const [notice, setNotice] = useState('')
  const list = useRead<Page<Department>>(token, tree ? null : pageUrl('/departments', page, { search, active }), revision)
  const hierarchy = useRead<DepartmentNode[]>(token, tree ? '/departments/tree' : null, revision)

  return <main className="workspace">
    <div className="heading"><div><h1>Departments</h1><p>Browse the department directory and hierarchy.</p></div>
      {admin && <button className="primary" onClick={() => setAction({ mode: 'new' })}>New department</button>}</div>
    {notice && <p className="notice" role="status">{notice}</p>}
    <nav className="leave-tabs" aria-label="Department views">
      <button aria-pressed={!tree} onClick={() => setTree(false)}>Directory</button>
      <button aria-pressed={tree} onClick={() => setTree(true)}>Hierarchy</button>
    </nav>
    <section className="panel" aria-label={tree ? 'Department hierarchy' : 'Department directory'}>
      {tree ? <div className="directory-content">
        <Problem text={hierarchy.problem} />
        {hierarchy.loading && <p role="status">Loading hierarchy…</p>}
        {hierarchy.data?.length === 0 && <p>No departments found.</p>}
        {hierarchy.data && <DepartmentTree nodes={hierarchy.data} />}
      </div> : <>
        <div className="filters">
          <label>Search<input placeholder="Department name or code" value={search} onChange={event => { setSearch(event.target.value); setPage(0) }} /></label>
          <label>Status<select value={active} onChange={event => { setActive(event.target.value); setPage(0) }}>
            <option value="">All statuses</option><option value="true">Active</option><option value="false">Inactive</option>
          </select></label>
        </div>
        <Problem text={list.problem} />
        <div className="table-scroll" aria-busy={list.loading}><table><thead><tr><th>Department</th><th>Parent</th><th>Status</th><th>Actions</th></tr></thead>
          <tbody>{list.data?.content.map(item => <tr key={item.id}>
            <td><strong>{item.departmentName}</strong><small>{item.departmentCode}</small></td><td>{item.parentDepartmentName || '—'}</td>
            <td><span className={'status ' + (item.active ? 'filled' : 'inactive')}>{item.active ? 'Active' : 'Inactive'}</span></td>
            <td><div className="actions"><button onClick={() => setAction({ mode: 'view', item })}>View</button>
              {admin && <><button onClick={() => setAction({ mode: 'edit', item })}>Edit</button>
                <button onClick={() => setAction({ mode: item.active ? 'deactivate' : 'activate', item })}>{item.active ? 'Deactivate' : 'Activate'}</button></>}
            </div></td></tr>)}
            {!list.data?.content.length && <tr><td className="empty" colSpan={4}>
              {list.loading ? 'Loading departments…' : list.problem ? 'Departments unavailable.' : 'No departments match your filters.'}
            </td></tr>}</tbody>
        </table></div>
        <Pager page={page} pages={list.data?.totalPages ?? 0} onPage={setPage} />
      </>}
      {(list.problem || hierarchy.problem) && <div className="pagination"><button onClick={() => setRevision(value => value + 1)}>Retry</button></div>}
    </section>
    {action && <DepartmentDialog token={token} action={action} onClose={() => setAction(null)}
      onSaved={() => { setNotice('Department changes saved.'); setAction(null); setPage(0); setRevision(value => value + 1) }} />}
  </main>
}

function DepartmentTree({ nodes }: { nodes: DepartmentNode[] }) {
  return <ul className="directory-tree">{nodes.map(node => <li key={node.id}>
    <div><strong>{node.departmentName}</strong><small>{node.departmentCode}{node.active ? '' : ' · Inactive'}</small></div>
    {node.children.length > 0 && <DepartmentTree nodes={node.children} />}
  </li>)}</ul>
}

function DepartmentDialog({ token, action, onClose, onSaved }: { token: string; action: DepartmentAction; onClose: () => void; onSaved: () => void }) {
  const { mode, item } = action
  const headers = auth(token)
  const parents = useDepartments(token, mode === 'new' || mode === 'edit')
  if (mode === 'view') return <Dialog title={item?.departmentName ?? 'Department'} onClose={onClose}>
    <dl className="directory-details">
      <div><dt>Code</dt><dd>{item?.departmentCode}</dd></div>
      <div><dt>Parent department</dt><dd>{item?.parentDepartmentName || '—'}</dd></div>
      <div><dt>Description</dt><dd>{item?.description || '—'}</dd></div>
    </dl><div className="dialog-actions"><button onClick={onClose}>Close</button></div>
  </Dialog>
  if (mode === 'activate' || mode === 'deactivate') {
    const title = mode === 'activate' ? 'Activate department' : 'Deactivate department'
    return <DialogForm title={title} label={title} onClose={onClose} onSaved={onSaved}
      onSave={() => mode === 'activate' ? api.patch('/departments/' + item?.id + '/activate', null, { headers })
        : api.delete('/departments/' + item?.id, { headers })}><p>{item?.departmentName}</p></DialogForm>
  }
  if (!parents.options) return <Dialog title="Department" onClose={onClose}>
    <Problem text={parents.problem} />{!parents.problem && <p role="status">Loading departments…</p>}
    <div className="dialog-actions"><button onClick={onClose}>Close</button></div>
  </Dialog>
  return <DialogForm title={mode === 'new' ? 'New department' : 'Edit department'} onClose={onClose} onSaved={onSaved}
    label={mode === 'new' ? 'Create department' : 'Save department'} onSave={form => {
      const data = { departmentName: text(form, 'name').trim(), description: optional(form, 'description'), parentDepartmentId: id(form, 'parent') }
      return mode === 'new' ? api.post('/departments', { ...data, departmentCode: text(form, 'code') }, { headers })
        : api.put('/departments/' + item?.id, data, { headers })
    }}>
    {mode === 'new' && <label>Department code<input name="code" pattern="[A-Za-z0-9_\x2D]+" maxLength={30} required /></label>}
    <label>Name<input name="name" defaultValue={item?.departmentName} maxLength={150} required /></label>
    <label>Parent department<select name="parent" defaultValue={item?.parentDepartmentId ?? ''}><option value="">None</option>
      {item?.parentDepartmentId && !parents.options.some(parent => parent.id === item.parentDepartmentId) &&
        <option value={item.parentDepartmentId}>{item.parentDepartmentName}</option>}
      {parents.options.filter(option => option.id !== item?.id).map(option =>
        <option value={option.id} key={option.id}>{option.departmentName}</option>)}
    </select></label>
    <label>Description<textarea name="description" defaultValue={item?.description} maxLength={2000} rows={3} /></label>
  </DialogForm>
}