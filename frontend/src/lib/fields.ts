import * as z from 'zod'

import { text } from '@/lib/i18n/en'

// Zod otherwise tries to compile schemas with eval, which the Content-Security-Policy blocks.
z.config({ jitless: true })

const { validation } = text

/** The rules shared by the forms. The server checks every one of them again. */
export const fields = {
  name: (min = 2, max = 120) =>
    z.string().trim().min(min, validation.length(min, max)).max(max, validation.length(min, max)),
  optional: (max: number) =>
    z
      .string()
      .trim()
      .max(max, validation.tooLong(max))
      .transform((value) => value || undefined),
  email: z.string().trim().max(254, validation.email).pipe(z.email(validation.email)),
  phone: z
    .string()
    .trim()
    .regex(/^$|^\+[1-9][0-9]{7,14}$/, validation.phone)
    .transform((value) => value || undefined),
  code: (max: number) =>
    z
      .string()
      .trim()
      .toUpperCase()
      .regex(new RegExp(`^[A-Z0-9]{1,${max}}$`), validation.code(max)),
  whole: (min: number, max: number) =>
    z
      .string()
      .trim()
      .regex(/^-?\d+$/, validation.range(min, max))
      .transform(Number)
      .refine((value) => value >= min && value <= max, validation.range(min, max)),
  choice: z.string().min(1, validation.choose),
  optionalChoice: z.string().transform((value) => value || undefined),
  date: z.string().min(1, validation.date),
  time: z.string().min(1, validation.time),
  flag: z.boolean(),
}
