import { Copy, ExternalLink } from 'lucide-react'
import { useState } from 'react'
import { toast } from 'sonner'
import * as z from 'zod'

import { ConfirmButton } from '@/components/ConfirmButton'
import { CheckField, FormDialog, SelectField, TextField } from '@/components/form'
import { Loaded, Page } from '@/components/Page'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Dialog } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { BranchPicker } from '@/features/auth/BranchPicker'
import { useBranch, type Branch } from '@/features/auth/session'
import { AddButton, InUse, RowButton } from '@/features/setup/parts'
import { api } from '@/lib/api/client'
import { useGet, type Schemas } from '@/lib/api/hooks'
import { fields } from '@/lib/fields'
import { text } from '@/lib/i18n/en'
import { clock } from '@/lib/time'

type Room = Schemas['RoomResponse']

export function RoomsPage() {
  const branches = useBranch()
  const { branch } = branches
  return (
    <Page title={text.rooms.title} actions={<BranchPicker {...branches} />}>
      {branch && (
        // A new branch starts with new forms.
        <div key={branch.id} className="grid items-start gap-5 lg:grid-cols-2">
          <Rooms branch={branch} />
          <div className="space-y-5">
            <Screens branch={branch} />
            <Announcements branch={branch} />
          </div>
        </div>
      )}
    </Page>
  )
}

const roomFields = {
  name: z.string().trim().min(1, text.validation.required).max(60, text.validation.tooLong(60)),
  currentDoctorId: fields.optionalChoice,
}
const addRoomSchema = z.object(roomFields)
const editRoomSchema = z.object({ ...roomFields, active: fields.flag })

function Rooms({ branch }: { branch: Branch }) {
  const query = useGet<Room[]>('/counters')
  const doctors = useGet<Schemas['DoctorResponse'][]>('/doctors')
  const departments = useGet<Schemas['DepartmentResponse'][]>('/departments')
  const here = new Set(departments.data?.filter((d) => d.branchId === branch.id).map((d) => d.id))
  const options = (doctors.data ?? [])
    .filter((doctor) => doctor.active && here.has(doctor.departmentId))
    .map((doctor) => ({ value: doctor.id, label: doctor.displayName }))
  const doctorField = (
    <SelectField
      name="currentDoctorId"
      label={text.rooms.doctorNow}
      placeholder={text.rooms.nobody}
      options={options}
    />
  )
  const refresh = ['counters', 'queues']
  return (
    <Card className="space-y-4">
      <div className="flex items-center justify-between gap-3">
        <h2 className="text-lg font-bold">{text.rooms.rooms}</h2>
        <FormDialog
          title={text.rooms.addRoom}
          schema={addRoomSchema}
          defaults={{ name: '', currentDoctorId: '' }}
          submitLabel={text.rooms.addRoom}
          onSave={(values) => api.post('/counters', { branchId: branch.id, ...values })}
          refresh={refresh}
          done={text.rooms.saved}
          trigger={(open) => <AddButton label={text.rooms.addRoom} onClick={open} />}
        >
          <TextField name="name" label={text.rooms.room} />
          {doctorField}
        </FormDialog>
      </div>
      <Loaded query={query}>
        {(all) => {
          const rooms = all.filter((room) => room.branchId === branch.id)
          if (rooms.length === 0) return <p className="text-ink-soft">{text.rooms.noRooms}</p>
          return (
            <ul className="divide-y divide-line">
              {rooms.map((room) => (
                <li key={room.id} className="flex items-center gap-3 py-3">
                  <div className="min-w-0 flex-1">
                    <p className="font-semibold">{room.name}</p>
                    <p className="truncate text-sm text-ink-soft">
                      {options.find(({ value }) => value === room.currentDoctorId)?.label ?? text.rooms.nobody}
                    </p>
                  </div>
                  {!room.active && <InUse active={false} />}
                  <FormDialog
                    title={text.rooms.editRoom}
                    schema={editRoomSchema}
                    defaults={{ name: room.name, currentDoctorId: room.currentDoctorId ?? '', active: room.active }}
                    onSave={(values) => api.patch(`/counters/${room.id}`, { ...values, version: room.version })}
                    refresh={refresh}
                    done={text.rooms.saved}
                    trigger={(open) => <RowButton label={text.common.edit} row={room.name} onClick={open} />}
                  >
                    <TextField name="name" label={text.rooms.room} />
                    {doctorField}
                    <CheckField name="active" label={text.common.active} hint={text.common.activeHint} />
                  </FormDialog>
                </li>
              ))}
            </ul>
          )
        }}
      </Loaded>
    </Card>
  )
}

const screenSchema = z.object({ name: fields.name(2, 60), queueId: fields.optionalChoice })

function Screens({ branch }: { branch: Branch }) {
  const query = useGet<Schemas['Screen'][]>('/displays')
  const queues = useGet<Schemas['QueueResponse'][]>('/queues')
  const [link, setLink] = useState<string | null>(null)
  const here = queues.data?.filter((queue) => queue.branchId === branch.id) ?? []
  return (
    <Card className="space-y-4">
      <div className="flex items-center justify-between gap-3">
        <h2 className="text-lg font-bold">{text.rooms.screens}</h2>
        <FormDialog
          title={text.rooms.addScreen}
          schema={screenSchema}
          defaults={{ name: '', queueId: '' }}
          submitLabel={text.rooms.addScreen}
          onSave={async ({ name, queueId }) => {
            const { key } = await api.post<Schemas['DisplayKeyResponse']>('/displays', {
              branchId: branch.id,
              name,
              queueIds: queueId ? [queueId] : [],
            })
            setLink(`${location.origin}/display/${key}`)
          }}
          refresh={['displays']}
          trigger={(open) => <AddButton label={text.rooms.addScreen} onClick={open} />}
        >
          <TextField name="name" label={text.rooms.screenName} />
          <SelectField
            name="queueId"
            label={text.rooms.queues}
            placeholder={text.rooms.allQueues}
            options={here.map((queue) => ({ value: queue.id, label: queue.name }))}
          />
        </FormDialog>
      </div>
      <p className="text-sm text-ink-soft">{text.rooms.screensBody}</p>
      <Loaded query={query}>
        {(all) => {
          const screens = all.filter((screen) => screen.branchId === branch.id)
          if (screens.length === 0) return <p className="text-ink-soft">{text.rooms.noScreens}</p>
          return (
            <ul className="divide-y divide-line">
              {screens.map((screen) => (
                <li key={screen.id} className="flex items-center gap-3 py-3">
                  <p className="min-w-0 flex-1 truncate font-semibold">{screen.name}</p>
                  {screen.active ? (
                    <ConfirmButton
                      label={text.rooms.switchOff}
                      name={`${text.rooms.switchOff}: ${screen.name}`}
                      title={text.rooms.switchOffTitle}
                      body={text.rooms.switchOffBody}
                      run={() => api.delete(`/displays/${screen.id}`)}
                      refresh={['displays']}
                    />
                  ) : (
                    <Badge>{text.rooms.switchedOff}</Badge>
                  )}
                </li>
              ))}
            </ul>
          )
        }}
      </Loaded>
      <Dialog open={link !== null} onOpenChange={() => setLink(null)} title={text.rooms.link} body={text.rooms.linkBody}>
        <div className="space-y-4">
          <Input readOnly aria-label={text.rooms.link} value={link ?? ''} onFocus={(event) => event.target.select()} />
          <div className="flex flex-wrap gap-3">
            <Button
              onClick={() =>
                void navigator.clipboard.writeText(link ?? '').then(
                  () => toast.success(text.rooms.copied),
                  () => toast.error(text.errors.unexpected),
                )
              }
            >
              <Copy aria-hidden />
              {text.rooms.copy}
            </Button>
            <Button asChild variant="outline">
              <a href={link ?? undefined} target="_blank" rel="noreferrer">
                <ExternalLink aria-hidden />
                {text.rooms.open}
              </a>
            </Button>
          </div>
        </div>
      </Dialog>
    </Card>
  )
}

const announcementSchema = z.object({ message: fields.name(2, 280), minutes: fields.whole(5, 1440) })

function Announcements({ branch }: { branch: Branch }) {
  const query = useGet<Schemas['AnnouncementResponse'][]>(`/announcements?branchId=${branch.id}`)
  return (
    <Card className="space-y-4">
      <div className="flex items-center justify-between gap-3">
        <h2 className="text-lg font-bold">{text.rooms.announcements}</h2>
        <FormDialog
          title={text.rooms.announce}
          body={text.rooms.announcementsBody}
          schema={announcementSchema}
          defaults={{ message: '', minutes: '60' }}
          submitLabel={text.rooms.announce}
          onSave={(values) => api.post('/announcements', { branchId: branch.id, ...values })}
          refresh={['announcements']}
          done={text.rooms.announced}
          trigger={(open) => <AddButton label={text.common.add} onClick={open} />}
        >
          <TextField name="message" label={text.rooms.message} />
          <TextField name="minutes" label={text.rooms.minutes} inputMode="numeric" />
        </FormDialog>
      </div>
      <Loaded query={query} empty={<p className="text-ink-soft">{text.rooms.noAnnouncements}</p>}>
        {(items) => (
          <ul className="divide-y divide-line">
            {items.map((item) => (
              <li key={item.id} className="flex items-center gap-3 py-3">
                <div className="min-w-0 flex-1">
                  <p className="font-semibold">{item.message}</p>
                  <p className="text-sm text-ink-soft">{text.rooms.until(clock(item.endsAt, branch.timezone))}</p>
                </div>
                <ConfirmButton
                  label={text.common.remove}
                  name={`${text.common.remove}: ${item.message}`}
                  title={`${text.common.remove}?`}
                  body={item.message}
                  run={() => api.delete(`/announcements/${item.id}`)}
                  refresh={['announcements']}
                />
              </li>
            ))}
          </ul>
        )}
      </Loaded>
    </Card>
  )
}
