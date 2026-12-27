import { PageHeader } from '@ui'

interface AdminSectionShellProps {
  title: string
  description?: string
  actions?: React.ReactNode
  children: React.ReactNode
}

export function AdminSectionShell({
  title,
  description,
  actions,
  children,
}: AdminSectionShellProps) {
  return (
    <div className="space-y-6">
      <PageHeader title={title} description={description} actions={actions} />
      {children}
    </div>
  )
}

/** One row of a `cg-metrics` list. */
export function AdminMetric({
  label,
  value,
  detail,
}: {
  label: string
  value: string
  detail?: string
}) {
  return (
    <div className="cg-metric">
      <p className="cg-metric-label">{label}</p>
      <p className="cg-metric-value">{value}</p>
      {detail && <p className="cg-metric-detail">{detail}</p>}
    </div>
  )
}
