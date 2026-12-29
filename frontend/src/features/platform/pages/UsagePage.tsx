import { Empty, Loaded, Page } from '@/components/Page'
import { Table } from '@/components/Table'
import { useGet, type Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'

type Usage = Schemas['Usage']
const counts = ['branches', 'doctors', 'patients', 'tokens', 'appointments'] as const

export function UsagePage() {
  const query = useGet<Usage[]>('/platform/usage')
  return (
    <Page title={text.platform.usageTitle} body={text.platform.usageBody}>
      <Loaded
        query={query}
        empty={<Empty title={text.platform.noHospitals} body={text.platform.noHospitalsBody} />}
      >
        {(hospitals) => (
          <Table
            label={text.platform.usageTitle}
            rows={hospitals}
            rowKey={(hospital) => hospital.organizationId}
            columns={[
              { head: text.platform.hospital, cell: (hospital) => <strong>{hospital.name}</strong> },
              ...counts.map((count) => ({
                head: text.platform[count],
                end: true,
                cell: (hospital: Usage) => hospital[count].toLocaleString('en-IN'),
              })),
            ]}
          />
        )}
      </Loaded>
    </Page>
  )
}
