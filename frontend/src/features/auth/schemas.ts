import * as z from 'zod'

import { fields, phoneNumber } from '@/lib/fields'
import { text } from '@/lib/i18n/en'

const { email } = fields

const newPassword = z
  .string()
  .min(10, text.validation.passwordShort)
  // The server's limit is in bytes, and one Devanagari letter takes three.
  .refine((value) => new TextEncoder().encode(value).length <= 72, text.validation.passwordLong)

export const profileFields = {
  fullName: z.string().trim().min(2, text.validation.fullName).max(120, text.validation.fullName),
  phone: phoneNumber,
}

export const signInSchema = z.object({ email, password: z.string().min(1, text.validation.required), code: z.string().trim() })
export const registerSchema = z.object({ email, password: newPassword, ...profileFields })
export const forgotSchema = z.object({ email })
export const resetSchema = z.object({ password: newPassword })
