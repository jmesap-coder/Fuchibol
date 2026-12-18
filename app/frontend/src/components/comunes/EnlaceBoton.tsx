import type { VariantProps } from 'class-variance-authority'
import { Link, type LinkProps } from 'react-router'

import { buttonVariants } from '@/components/ui/button'
import { cn } from '@/lib/utils'

/** Enlace de navegación con aspecto de botón (sigue siendo un enlace para los lectores de pantalla). */
export function EnlaceBoton({ className, variant, size, ...props }: LinkProps & VariantProps<typeof buttonVariants>) {
  return <Link className={cn(buttonVariants({ variant, size }), className)} {...props} />
}
