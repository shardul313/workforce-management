import { useEffect, useState } from 'react'
import { isAxiosError } from 'axios'
import api from './api/axios'

export type DashboardDestination = 'positions' | 'leave' | 'inbox' | 'workflows' | 'imports'
type LeaveStatus = 'PENDING' | 'APPROVED' | 'REJECTED'
type ImportStatus = 'QUEUED' | 'PROCESSING' | 'COMPLETED' | 'COMPLETED_WITH_ERRORS' | 'FAILED'
type Balance = { leaveTypeId: number; name: string; availableDays: number; allocatedDays: number; reservedDays: number; consumedDays: number }
type LeaveItem = { id: number; leaveTypeName: string; startDate: string; endDate: string; workingDays: number; status: LeaveStatus; currentStepName: string | null }
type ApprovalItem = { id: number; employeeName: string; leaveTypeName: string; startDate: string; endDate: string; currentStepName: string }
type ImportItem = { id: number; filename: string; status: ImportStatus; totalRows: number; processedRows: number; failedRows: number }
type DashboardData = {
  scope: 'ORGANIZATION' | 'TEAM' | 'PERSONAL'
  date: string
  profile: { employeeName: string; departmentName: string; positionTitle: string | null }
  organization?: {
    activeEmployees: number; activeDepartments: number; filledPositions: number; vacantPositions: number
    departmentHeadcount: { departmentId: number; name: string; activeEmployees: number }[]
  }
  team?: { activeReports: number; directReports: number; onLeaveToday: number }
  approvals?: { pendingCount: number; recent: ApprovalItem[] }
  adminActivity?: { activeWorkflow: { name: string; version: number } | null; recentImports: ImportItem[] }
  balances: Balance[]
  recentLeave: LeaveItem[]
}

const scopeNames = { ORGANIZATION: 'Organization overview', TEAM: 'Team overview', PERSONAL: 'Personal overview' }
const leaveLabels: Record<LeaveStatus, string> = { PENDING: 'Pending', APPROVED: 'Approved', REJECTED: 'Rejected' }
const importLabels: Record<ImportStatus, string> = {
  QUEUED: 'Queued', PROCESSING: 'Processing', COMPLETED: 'Completed',
  COMPLETED_WITH_ERRORS: 'Completed with errors', FAILED: 'Failed',
}
const importStyles: Record<ImportStatus, string> = {
  QUEUED: 'inactive', PROCESSING: 'leave-pending', COMPLETED: 'filled',
  COMPLETED_WITH_ERRORS: 'leave-pending', FAILED: 'leave-rejected',
}

const shortDate = (date: string) => new Date(date + 'T00:00:00').toLocaleDateString(undefined, { day: 'numeric', month: 'short' })
const range = (start: string, end: string) => start === end ? shortDate(start) : shortDate(start) + ' – ' + shortDate(end)
const count = (value: number) => value.toLocaleString()

function Metric({ label, value }: { label: string; value: number }) {
  return <div className="panel dashboard-metric"><dt>{label}</dt><dd>{count(value)}</dd></div>
}

export default function Dashboard({ token, onNavigate }: { token: string; onNavigate: (destination: DashboardDestination) => void }) {
  const [data, setData] = useState<DashboardData | null>(null)
  const [loading, setLoading] = useState(true)
  const [problem, setProblem] = useState('')
  const [refresh, setRefresh] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    api.get<{ data: DashboardData }>('/dashboard', {
      headers: { Authorization: 'Bearer ' + token }, signal: controller.signal,
    }).then(response => {
      if (!controller.signal.aborted) setData(response.data.data)
    }).catch(error => {
      if (controller.signal.aborted) return
      setProblem(isAxiosError<{ message?: string }>(error)
        ? error.response?.data?.message || (error.response?.status === 401 ? 'Sign in again to view your dashboard.' : 'Unable to load the dashboard.')
        : 'Unable to load the dashboard.')
    }).finally(() => {
      if (!controller.signal.aborted) setLoading(false)
    })
    return () => controller.abort()
  }, [token, refresh])

  const refreshDashboard = () => { setProblem(''); setLoading(true); setRefresh(value => value + 1) }
  const organization = data?.organization
  const team = data?.team
  const approvals = data?.approvals
  const maxHeadcount = Math.max(1, ...(organization?.departmentHeadcount.map(department => department.activeEmployees) ?? []))

  return <main className="workspace dashboard" aria-busy={loading}>
    <div className="heading dashboard-heading">
      <div><h1>Dashboard</h1>{data && <p>{scopeNames[data.scope]}</p>}</div>
      <button onClick={refreshDashboard} disabled={loading}>{loading ? 'Loading…' : 'Refresh'}</button>
    </div>
    {problem && <p className="error" role="alert">{problem}</p>}
    {!data && loading && <p className="dashboard-loading" role="status">Loading dashboard…</p>}
    {data && <>
      <section className="dashboard-profile" aria-label="Your profile">
        <div>
          <time dateTime={data.date}>{new Date(data.date + 'T00:00:00').toLocaleDateString(undefined, {
            weekday: 'long', day: 'numeric', month: 'long', year: 'numeric',
          })}</time>
          <h2>{data.profile.employeeName}</h2>
          <p>{[data.profile.positionTitle, data.profile.departmentName].filter(Boolean).join(' · ')}</p>
        </div>
        <div className="actions">
          <button onClick={() => onNavigate('leave')}>My leave</button>
          {approvals && <button className="dashboard-highlight" onClick={() => onNavigate('inbox')}>Approval inbox</button>}
        </div>
      </section>

      {(organization || team) && <dl className="dashboard-metrics" aria-label={organization ? 'Organization metrics' : 'Team metrics'}>
        {organization && <>
          <Metric label="Active employees" value={organization.activeEmployees} />
          <Metric label="Active departments" value={organization.activeDepartments} />
          <Metric label="Filled positions" value={organization.filledPositions} />
          <Metric label="Vacant positions" value={organization.vacantPositions} />
        </>}
        {team && <>
          <Metric label="Active team members" value={team.activeReports} />
          <Metric label="Active direct reports" value={team.directReports} />
          <Metric label="Team on leave today" value={team.onLeaveToday} />
        </>}
        {approvals && <Metric label="Awaiting your approval" value={approvals.pendingCount} />}
      </dl>}

      <div className="dashboard-grid">
        {organization && <section className="panel dashboard-panel">
          <div className="dashboard-panel-heading"><h2>{organization.activeDepartments > organization.departmentHeadcount.length ? "Largest departments by headcount" : "Headcount by department"}</h2>
            <button onClick={() => onNavigate('positions')}>View positions</button></div>
          {organization.departmentHeadcount.length > 0 ? <ul className="dashboard-departments">
            {organization.departmentHeadcount.map(department => <li key={department.departmentId}>
              <div><span>{department.name}</span><strong>{count(department.activeEmployees)}</strong></div>
              <div className="dashboard-track" aria-hidden="true">
                <span style={{ width: (department.activeEmployees / maxHeadcount * 100) + '%' }} />
              </div>
            </li>)}
          </ul> : <p className="dashboard-empty">No active departments found.</p>}
        </section>}

        {approvals && <section className="panel dashboard-panel">
          <div className="dashboard-panel-heading"><h2>Pending approvals</h2>
            <button onClick={() => onNavigate('inbox')}>Open inbox</button></div>
          {approvals.recent.length > 0 ? <ul className="dashboard-list">
            {approvals.recent.map(item => <li key={item.id}>
              <div><strong>{item.employeeName}</strong><small>{item.leaveTypeName} · {range(item.startDate, item.endDate)}</small></div>
              <span className="status leave-pending">{item.currentStepName}</span>
            </li>)}
          </ul> : <p className="dashboard-empty">No requests await your decision.</p>}
        </section>}

        <section className="panel dashboard-panel">
          <div className="dashboard-panel-heading"><h2>My leave balances</h2><span>{data.date.slice(0, 4)}</span></div>
          {data.balances.length > 0 ? <ul className="dashboard-balances">
            {data.balances.map(balance => <li key={balance.leaveTypeId}>
              <strong>{balance.name}</strong>
              <p><b>{count(balance.availableDays)}</b> days available</p>
              <small>{count(balance.allocatedDays)} allocated · {count(balance.reservedDays)} reserved · {count(balance.consumedDays)} used</small>
            </li>)}
          </ul> : <p className="dashboard-empty">No leave balances are available.</p>}
        </section>

        <section className="panel dashboard-panel">
          <div className="dashboard-panel-heading"><h2>My recent leave</h2>
            <button onClick={() => onNavigate('leave')}>View requests</button></div>
          {data.recentLeave.length > 0 ? <ul className="dashboard-list">
            {data.recentLeave.map(item => <li key={item.id}>
              <div><strong>{item.leaveTypeName}</strong><small>{range(item.startDate, item.endDate)} · {item.workingDays} {item.workingDays === 1 ? 'day' : 'days'}</small>
                {item.currentStepName && <small>{item.currentStepName}</small>}</div>
              <span className={'status leave-' + item.status.toLowerCase()}>{leaveLabels[item.status]}</span>
            </li>)}
          </ul> : <p className="dashboard-empty">You have no leave requests yet.</p>}
        </section>

        {data.adminActivity && <>
          <section className="panel dashboard-panel">
            <div className="dashboard-panel-heading"><h2>My recent imports</h2>
              <button onClick={() => onNavigate('imports')}>View imports</button></div>
            {data.adminActivity.recentImports.length > 0 ? <ul className="dashboard-list">
              {data.adminActivity.recentImports.map(job => <li key={job.id}>
                <div><strong className="import-file-name">{job.filename}</strong>
                  {job.totalRows > 0 && <small>{count(job.processedRows)} of {count(job.totalRows)} processed · {count(job.failedRows)} failed</small>}</div>
                <span className={'status ' + importStyles[job.status]}>{importLabels[job.status]}</span>
              </li>)}
            </ul> : <p className="dashboard-empty">You have no import jobs yet.</p>}
          </section>

          <section className="panel dashboard-panel">
            <div className="dashboard-panel-heading"><h2>Active leave workflow</h2>
              <button onClick={() => onNavigate('workflows')}>View workflows</button></div>
            {data.adminActivity.activeWorkflow
              ? <div className="dashboard-workflow"><strong>{data.adminActivity.activeWorkflow.name}</strong>
                <span className="status filled">Version {data.adminActivity.activeWorkflow.version}</span></div>
              : <p className="dashboard-empty">No active leave workflow.</p>}
          </section>
        </>}
      </div>
    </>}
  </main>
}