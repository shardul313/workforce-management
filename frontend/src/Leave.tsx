import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { isAxiosError } from 'axios'
import api from './api/axios'

type Balance = { leaveTypeId: number; name: string; active: boolean; allocatedDays: number; reservedDays: number; consumedDays: number; availableDays: number }
type Request = { id: number; employeeName: string; leaveTypeName: string; startDate: string; endDate: string; workingDays: number; status: string; reason: string; currentStepId: number | null; currentStepName: string | null; workflowVersion: number }
type Detail = { request: Request; steps: { id: number; name: string; status: string; comment: string | null }[] }
type Page = { content: Pick<Request, 'id' | 'employeeName' | 'leaveTypeName' | 'startDate' | 'endDate' | 'workingDays' | 'status' | 'currentStepName'>[]; totalPages: number }
type Envelope<T> = { data: T }
type Employee = { id: number; employeeId: string; firstName: string; lastName: string }
type Tab = 'requests' | 'inbox' | 'overview' | 'allocations'

const yearNow = new Date().getFullYear()
const dateLabel = (value: string) => new Date(value + 'T00:00:00').toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' })
const statusLabel = (value: string) => value.charAt(0) + value.slice(1).toLowerCase()
const message = (error: unknown) => isAxiosError<{ message?: string }>(error)
  ? error.response?.data?.message || (error.response?.status === 401 ? 'Sign in again to continue.' : 'Unable to complete the leave request.')
  : 'Unable to complete the leave request.'

export default function Leave({ token, roles, initialTab }: { token: string; roles: string[]; initialTab: 'requests' | 'inbox' }) {
  const admin = roles.includes('ROLE_HR_ADMIN')
  const canApprove = admin || roles.includes('ROLE_MANAGER')
  const [tab, setTab] = useState<Tab>(initialTab === 'inbox' && canApprove ? 'inbox' : 'requests')
  const [year, setYear] = useState(yearNow)
  const [status, setStatus] = useState('')
  const [search, setSearch] = useState('')
  const [page, setPage] = useState(0)
  const [listing, setListing] = useState<Page | null>(null)
  const [balances, setBalances] = useState<Balance[]>([])
  const [loading, setLoading] = useState(true)
  const [problem, setProblem] = useState('')
  const [balanceProblem, setBalanceProblem] = useState('')
  const [notice, setNotice] = useState('')
  const [revision, setRevision] = useState(0)
  const [selection, setSelection] = useState<number | 'new' | null>(null)
  const showAction = tab !== 'overview' || admin

  useEffect(() => {
    if (tab === 'allocations') return
    const controller = new AbortController()
    const headers = { Authorization: 'Bearer ' + token }
    api.get<Envelope<Page>>('/leave/' + tab, {
      headers, signal: controller.signal,
      params: { page, status: tab === 'inbox' ? undefined : status || undefined, search: tab === 'overview' ? search : undefined },
    }).then(({ data }) => {
      if (controller.signal.aborted) return
      setListing(data.data)
      if (page > 0 && page >= data.data.totalPages) setPage(Math.max(0, data.data.totalPages - 1))
    }).catch(error => {
      if (!controller.signal.aborted) { setListing(null); setProblem(message(error)) }
    }).finally(() => {
      if (!controller.signal.aborted) setLoading(false)
    })
    return () => controller.abort()
  }, [tab, page, status, search, revision, token])

  useEffect(() => {
    const controller = new AbortController()
    api.get<Envelope<Balance[]>>('/leave/balances', {
      headers: { Authorization: 'Bearer ' + token }, signal: controller.signal, params: { year },
    }).then(response => {
      if (!controller.signal.aborted) { setBalances(response.data.data); setBalanceProblem('') }
    }).catch(error => {
      if (!controller.signal.aborted) { setBalances([]); setBalanceProblem(message(error)) }
    })
    return () => controller.abort()
  }, [year, revision, token])

  function changeTab(next: Tab) {
    if (tab === next) return
    setTab(next); setPage(0); setStatus(''); setSearch(''); setProblem(''); setListing(null); setLoading(true); setNotice('')
  }

  function saved(result: string) {
    if (selection === 'new') {
      changeTab('requests'); setStatus(''); setPage(0)
    }
    setSelection(null); setNotice(result); setProblem(''); setRevision(value => value + 1)
  }

  return <main className="workspace leave">
    <div className="heading">
      <div><h1>Leave management</h1><p>Check balances, submit requests, and track approvals.</p></div>
      <button className="primary" onClick={() => setSelection('new')} disabled={!balances.some(item => item.active)}>+ Request leave</button>
    </div>
    <nav className="leave-tabs" aria-label="Leave management">
      <button aria-pressed={tab === 'requests'} onClick={() => changeTab('requests')}>My leave</button>
      {canApprove && <button aria-pressed={tab === 'inbox'} onClick={() => changeTab('inbox')}>Approval inbox</button>}
      {canApprove && <button aria-pressed={tab === 'overview'} onClick={() => changeTab('overview')}>{admin ? 'Organization leave' : 'Team leave'}</button>}
      {admin && <button aria-pressed={tab === 'allocations'} onClick={() => changeTab('allocations')}>Balance allocations</button>}
    </nav>

    {notice && <p className="notice" role="status">{notice}</p>}
    {tab === 'requests' && <section className="leave-balances" aria-label="My leave balances">
      <div className="leave-section-heading"><h2>My balances</h2>
        <label>Year<select value={year} onChange={event => { setYear(Number(event.target.value)); setBalances([]); setBalanceProblem('') }}>
          {[yearNow - 1, yearNow, yearNow + 1].map(value => <option key={value}>{value}</option>)}
        </select></label>
      </div>
      {balanceProblem && <p className="error" role="alert">{balanceProblem} <button onClick={() => setRevision(value => value + 1)}>Retry</button></p>}
      <div className="balance-grid">
        {balances.map(item => <article className="panel balance-card" key={item.leaveTypeId}>
          <h3>{item.name}{!item.active && ' (inactive)'}</h3>
          <p><strong>{item.availableDays}</strong> days available</p>
          <small>{item.allocatedDays} allocated · {item.reservedDays} reserved · {item.consumedDays} used</small>
        </article>)}
      </div>
    </section>}

    {tab === 'allocations' ? <Allocations token={token} /> : <section className="panel" aria-label="Leave requests">
      <div className="filters leave-list-heading">
        <h2>{tab === 'inbox' ? 'Awaiting your decision' : tab === 'overview' ? (admin ? 'Organization leave requests' : 'Team leave status') : 'My requests'}</h2>
        {tab === 'overview' && <label>Employee<input value={search} placeholder="Name or employee code" onChange={event => {
          setSearch(event.target.value); setPage(0); setLoading(true); setListing(null); setProblem('')
        }} /></label>}
        {tab !== 'inbox' && <label>Status<select value={status} onChange={event => {
          setStatus(event.target.value); setPage(0); setLoading(true); setListing(null); setProblem('')
        }}>
          <option value="">All statuses</option><option value="PENDING">Pending</option>
          <option value="APPROVED">Approved</option><option value="REJECTED">Rejected</option>
        </select></label>}
      </div>
      {problem && <p className="error" role="alert">{problem} <button onClick={() => { setProblem(''); setLoading(true); setRevision(value => value + 1) }}>Retry</button></p>}
      <div className="table-scroll" aria-busy={loading}>
        <table><thead><tr><th>{tab === 'requests' ? 'Leave type' : 'Employee and leave type'}</th><th>Dates</th><th>Working days</th><th>Status</th>{showAction && <th>Action</th>}</tr></thead>
          <tbody>{listing?.content.map(item => <tr key={item.id}>
            <td><strong>{tab === 'requests' ? item.leaveTypeName : item.employeeName}</strong>
              {tab !== 'requests' && <small>{item.leaveTypeName}</small>}</td>
            <td>{dateLabel(item.startDate)} to {dateLabel(item.endDate)}</td><td>{item.workingDays}</td>
            <td><span className={'status leave-' + item.status.toLowerCase()}>{statusLabel(item.status)}</span>
              {item.currentStepName && <small>{item.currentStepName}</small>}</td>
            {showAction && <td><button onClick={() => setSelection(item.id)}>{tab === 'inbox' ? 'Review' : 'View details'}</button></td>}
          </tr>)}
          {!listing?.content.length && <tr><td className="empty" colSpan={showAction ? 5 : 4}>
            {loading ? 'Loading requests…' : problem ? 'Requests unavailable.' : tab === 'inbox' ? 'No requests await your decision.' : 'No leave requests found.'}
          </td></tr>}</tbody>
        </table>
      </div>
      <div className="pagination"><span>Page {page + 1} of {Math.max(1, listing?.totalPages ?? 1)}</span>
        <div className="actions">
          <button disabled={page === 0 || loading} onClick={() => { setPage(page - 1); setLoading(true) }}>Previous</button>
          <button disabled={loading || page + 1 >= (listing?.totalPages ?? 0)} onClick={() => { setPage(page + 1); setLoading(true) }}>Next</button>
        </div>
      </div>
    </section>}
    {selection !== null && <RequestDialog selection={selection} review={tab === 'inbox'} token={token} balances={balances}
      onClose={() => setSelection(null)} onSaved={saved} />}
  </main>
}

function RequestDialog({ selection, review, token, balances, onClose, onSaved }: {
  selection: number | 'new'; review: boolean; token: string; balances: Balance[]; onClose: () => void; onSaved: (result: string) => void
}) {
  const [detail, setDetail] = useState<Detail | null>(null)
  const [problem, setProblem] = useState('')
  const [busy, setBusy] = useState(false)
  const [decision, setDecision] = useState('approve')
  const isNew = selection === 'new'

  useEffect(() => {
    if (selection === 'new') return
    const controller = new AbortController()
    api.get<Envelope<Detail>>('/leave/requests/' + selection, {
      headers: { Authorization: 'Bearer ' + token }, signal: controller.signal,
    }).then(response => {
      if (!controller.signal.aborted) setDetail(response.data.data)
    }).catch(error => {
      if (!controller.signal.aborted) setProblem(message(error))
    })
    return () => controller.abort()
  }, [selection, token])

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const headers = { Authorization: 'Bearer ' + token }
    setBusy(true); setProblem('')
    try {
      if (isNew) {
        await api.post('/leave/requests', { leaveTypeId: Number(form.get('type')), startDate: form.get('start'),
          endDate: form.get('end'), reason: form.get('reason') }, { headers })
        onSaved('Leave request submitted.')
      } else if (detail?.request.currentStepId) {
        await api.post('/leave/requests/' + selection + '/decision', {
          stepId: detail.request.currentStepId, approved: decision === 'approve', comment: form.get('comment'),
        }, { headers })
        onSaved('Decision recorded.')
      }
    } catch (error) {
      setProblem(message(error))
    } finally {
      setBusy(false)
    }
  }

  return <dialog ref={element => { if (element && !element.open) element.showModal() }} aria-labelledby="leave-dialog-title"
    onCancel={event => { event.preventDefault(); if (!busy) onClose() }}>
    <h2 id="leave-dialog-title">{isNew ? 'Request leave' : review ? 'Review leave request' : 'Leave request details'}</h2>
    {problem && <p className="error" role="alert">{problem}</p>}
    {isNew ? <form onSubmit={save}>
      <label>Leave type<select name="type" defaultValue="" required><option value="">Select a leave type</option>
        {balances.filter(item => item.active).map(item => <option key={item.leaveTypeId} value={item.leaveTypeId}>{item.name}</option>)}
      </select></label>
      <div className="leave-dates"><label>Start date<input name="start" type="date" required /></label>
        <label>End date<input name="end" type="date" required /></label></div>
      <p className="dialog-context">Choose dates in the same calendar year. Saturdays and Sundays are excluded.</p>
      <label>Reason<textarea name="reason" maxLength={2000} rows={3} required /></label>
      <div className="dialog-actions"><button type="button" onClick={onClose} disabled={busy}>Cancel</button>
        <button className="primary" disabled={busy}>{busy ? 'Submitting…' : 'Submit request'}</button></div>
    </form> : <>
      {!detail && !problem && <p role="status">Loading request…</p>}
      {detail && <div className="leave-detail">
        <p><strong>{detail.request.employeeName}</strong> · {detail.request.leaveTypeName}</p>
        <p>{dateLabel(detail.request.startDate)} to {dateLabel(detail.request.endDate)} · {detail.request.workingDays} working days</p>
        <p className="leave-reason">{detail.request.reason}</p>
        <h3>Approval steps · Version {detail.request.workflowVersion}</h3>
        <ul className="history">{detail.steps.map(step => <li key={step.id}>
          <strong>{step.name}</strong><span>{statusLabel(step.status)}</span>
          {step.comment && <p className="leave-reason">{step.comment}</p>}
        </li>)}</ul>
      </div>}
      {review && detail?.request.currentStepId ? <form onSubmit={save}>
        <label>Decision<select value={decision} onChange={event => setDecision(event.target.value)}>
          <option value="approve">Approve</option><option value="reject">Reject</option>
        </select></label>
        <label>{decision === 'reject' ? 'Rejection reason' : 'Comment (optional)'}
          <textarea name="comment" maxLength={2000} rows={2} required={decision === 'reject'} /></label>
        <div className="dialog-actions"><button type="button" onClick={onClose} disabled={busy}>Close</button>
          <button className="primary" disabled={busy}>{busy ? 'Saving…' : 'Record decision'}</button></div>
      </form> : <div className="dialog-actions"><button onClick={onClose}>Close</button></div>}
    </>}
  </dialog>
}

function Allocations({ token }: { token: string }) {
  const [search, setSearch] = useState('')
  const [people, setPeople] = useState<Employee[]>([])
  const [person, setPerson] = useState<Employee | null>(null)
  const [year, setYear] = useState(yearNow)
  const [balances, setBalances] = useState<Balance[]>([])
  const [problem, setProblem] = useState('')
  const [notice, setNotice] = useState('')
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    if (!search.trim()) return
    const controller = new AbortController()
    const timer = window.setTimeout(() => {
      api.get<Envelope<{ content: Employee[] }>>('/employees', {
        headers: { Authorization: 'Bearer ' + token }, signal: controller.signal, params: { search, size: 20 },
      }).then(response => {
        if (!controller.signal.aborted) setPeople(response.data.data.content)
      }).catch(error => { if (!controller.signal.aborted) setProblem(message(error)) })
    }, 220)
    return () => { controller.abort(); window.clearTimeout(timer) }
  }, [search, token])

  useEffect(() => {
    if (!person) return
    const controller = new AbortController()
    api.get<Envelope<Balance[]>>('/leave/employees/' + person.id + '/balances', {
      headers: { Authorization: 'Bearer ' + token }, signal: controller.signal, params: { year },
    }).then(response => { if (!controller.signal.aborted) setBalances(response.data.data) })
      .catch(error => { if (!controller.signal.aborted) setProblem(message(error)) })
    return () => controller.abort()
  }, [person, year, token])

  async function save(event: FormEvent<HTMLFormElement>, typeId: number) {
    event.preventDefault()
    if (!person) return
    const days = Number(new FormData(event.currentTarget).get('days'))
    setBusy(true); setProblem(''); setNotice('')
    try {
      const { data } = await api.put<Envelope<Balance[]>>('/leave/employees/' + person.id + '/balances/' + typeId,
        { allocatedDays: days }, { headers: { Authorization: 'Bearer ' + token }, params: { year } })
      setBalances(data.data); setNotice('Allocation updated.')
    } catch (error) {
      setProblem(message(error))
    } finally {
      setBusy(false)
    }
  }

  return <section className="panel allocation-panel">
    <div className="leave-section-heading"><h2>Employee leave allocations</h2></div>
    <div className="allocation-select">
      <label>Find employee<input placeholder="Name or employee code" value={search} disabled={busy}
        onChange={event => { setSearch(event.target.value); setPeople([]); setProblem(''); setNotice('') }} /></label>
      <label>Employee<select value={person?.id ?? ''} disabled={busy} onChange={event => {
        setPerson(people.find(item => item.id === Number(event.target.value)) ?? null); setBalances([]); setProblem(''); setNotice('')
      }}>
        <option value="">{search ? 'Select an employee' : 'Search for an employee first'}</option>
        {person && !people.some(item => item.id === person.id) && <option value={person.id}>{person.firstName} {person.lastName}</option>}
        {people.map(item => <option key={item.id} value={item.id}>{item.firstName} {item.lastName} · {item.employeeId}</option>)}
      </select></label>
      <label>Year<select value={year} disabled={busy} onChange={event => {
        setYear(Number(event.target.value)); setBalances([]); setProblem(''); setNotice('')
      }}>
        {[yearNow - 1, yearNow, yearNow + 1].map(value => <option key={value}>{value}</option>)}
      </select></label>
    </div>
    {problem && <p className="error" role="alert">{problem}</p>}
    {notice && <p className="notice" role="status">{notice}</p>}
    {balances.map(item => <form className="allocation-row" key={item.leaveTypeId + '-' + item.allocatedDays}
      onSubmit={event => void save(event, item.leaveTypeId)}>
      <div><strong>{item.name}</strong><small>{item.reservedDays} reserved · {item.consumedDays} used · {item.availableDays} available</small></div>
      <label>Allocated days<input name="days" type="number" required min={item.reservedDays + item.consumedDays}
        max={2147483647} defaultValue={item.allocatedDays} disabled={!item.active || busy} /></label>
      <button disabled={!item.active || busy}>Save allocation</button>
    </form>)}
  </section>
}