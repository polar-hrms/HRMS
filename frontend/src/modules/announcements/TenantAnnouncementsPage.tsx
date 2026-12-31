import { useQuery } from '@tanstack/react-query'
import { Megaphone } from 'lucide-react'
import { Card } from '../../components/ui/Card'
import { EmptyState } from '../../components/ui/EmptyState'
import { ErrorState } from '../../components/ui/ErrorState'
import { PageHeader } from '../../components/ui/PageHeader'
import { SkeletonCards } from '../../components/ui/Skeleton'
import { formatPlatformDateTime } from '../platform/format'
import { fetchTenantAnnouncements } from '../platform/api'

/**
 * PADM-023: tenant-facing list of platform announcements sent to this tenant.
 * Read-only; tenants never see other tenants' delivery rows.
 */
export function TenantAnnouncementsPage() {
  const query = useQuery({
    queryKey: ['tenant-announcements'],
    queryFn: fetchTenantAnnouncements,
    retry: false,
  })

  const announcements = query.data ?? []

  return (
    <div className="mx-auto max-w-4xl space-y-4">
      <PageHeader
        title="Announcements"
        description="Messages sent by the platform team to your organization."
      />
      {query.isLoading && <SkeletonCards count={2} />}
      {query.isError && (
        <ErrorState
          error={query.error}
          fallback="Unable to load announcements."
          onRetry={() => void query.refetch()}
        />
      )}
      {query.isSuccess && announcements.length === 0 && (
        <EmptyState
          icon={Megaphone}
          title="No announcements yet"
          description="Platform announcements sent to your organization appear here."
        />
      )}
      {query.isSuccess && announcements.length > 0 && (
        <ul className="space-y-3">
          {announcements.map((announcement) => (
            <li key={announcement.announcementId}>
              <Card as="article">
                <h2 className="text-base font-semibold text-text-primary">
                  {announcement.title}
                </h2>
                <p className="mt-2 whitespace-pre-wrap text-sm text-text-secondary">
                  {announcement.body}
                </p>
                <p className="mt-3 text-xs text-text-muted">
                  Sent {formatPlatformDateTime(announcement.sentAt ?? announcement.createdAt)}
                </p>
              </Card>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
