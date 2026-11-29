import { useState } from 'react'
import type { ReactNode } from 'react'
import { errorText } from './directoryData'

export function Pager({ page, pages, onPage }: { page: number; pages: number; onPage: (page: number) => void }) {
  return <div className="pagination"><span>Page {page + 1} of {Math.max(1, pages)}</span><div className="actions">
    <button disabled={page === 0} onClick={() => onPage(page - 1)}>Previous</button>
    <button disabled={page + 1 >= pages} onClick={() => onPage(page + 1)}>Next</button>
  </div></div>
}

export function Dialog({ title, children, onClose, busy = false }: {
  title: string; children: ReactNode; onClose: () => void; busy?: boolean
}) {
  return <dialog className="directory-dialog" ref={element => { if (element && !element.open) element.showModal() }}
    aria-labelledby="directory-dialog-title" onCancel={event => { event.preventDefault(); if (!busy) onClose() }}>
    <h2 id="directory-dialog-title">{title}</h2>{children}
  </dialog>
}

export function Problem({ text }: { text: string }) {
  return text ? <p className="error" role="alert">{text}</p> : null
}

export function FormButtons({ onClose, busy, label = 'Save changes' }: { onClose: () => void; busy: boolean; label?: string }) {
  return <div className="dialog-actions"><button type="button" disabled={busy} onClick={onClose}>Cancel</button>
    <button className="primary" disabled={busy}>{busy ? 'Saving…' : label}</button></div>
}

export function DialogForm({ title, onClose, onSave, onSaved, children, label }: {
  title: string; onClose: () => void; onSave: (form: FormData) => Promise<unknown>;
  onSaved: () => void; children: ReactNode; label?: string
}) {
  const [busy, setBusy] = useState(false)
  const [problem, setProblem] = useState('')
  return <Dialog title={title} onClose={onClose} busy={busy}>
    <Problem text={problem} />
    <form onSubmit={event => {
      event.preventDefault()
      if (busy) return
      const form = new FormData(event.currentTarget)
      setBusy(true); setProblem('')
      void onSave(form).then(onSaved).catch(error => setProblem(errorText(error))).finally(() => setBusy(false))
    }}>
      <fieldset className="directory-fields" disabled={busy}>{children}</fieldset>
      <FormButtons onClose={onClose} busy={busy} label={label} />
    </form>
  </Dialog>
}

