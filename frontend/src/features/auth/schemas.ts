import { z } from 'zod'

import { text } from '@/lib/i18n/en'

// Zod otherwise tries to compile schemas with eval, which the Content-Security-Policy blocks.
z.config({ jitless: true })

const email = z.string().trim().max(254, text.validation.email).pipe(z.email(text.validation.email))

const newPassword = z
  .string()
  .min(10, text.validation.passwordShort)
  // The server's limit is in bytes, and one Devanagari letter takes three.
  .refine((value) => new TextEncoder().encode(value).length <= 72, text.validation.passwordLong)

export const profileFields = {
  fullName: z.string().trim().min(2, text.validation.fullName).max(120, text.validation.fullName),
  phone: z
    .string()
    .trim()
    .regex(/^$|^\+[1-9][0-9]{7,14}$/, text.validation.phone),
}

export const signInSchema = z.object({ email, password: z.string().min(1, text.validation.required) })
export const registerSchema = z.object({ email, password: newPassword, ...profileFields })
export const forgotSchema = z.object({ email })
export const resetSchema = z.object({ password: newPassword })
