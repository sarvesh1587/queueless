import { Link } from 'react-router'

import { Empty } from '@/components/Page'
import { StatusPage } from '@/components/StatusPage'
import { Button } from '@/components/ui/button'
import { text } from '@/lib/i18n/en'

export function CrashPage() {
  return (
    <StatusPage
      title={text.errors.pageCrashedTitle}
      body={text.errors.pageCrashedBody}
      action={<Button onClick={() => window.location.reload()}>{text.errors.reload}</Button>}
    />
  )
}

export function NotFoundPage() {
  return (
    <StatusPage
      title={text.errors.notFoundTitle}
      body={text.errors.notFoundBody}
      action={
        <Button asChild>
          <Link to="/">{text.errors.backHome}</Link>
        </Button>
      }
    />
  )
}

/** The same news inside the app, with the menu still there. */
export function NothingHere() {
  return (
    <Empty
      title={text.errors.notFoundTitle}
      body={text.errors.notFoundBody}
      action={
        <Button asChild>
          <Link to="/">{text.errors.backHome}</Link>
        </Button>
      }
    />
  )
}
