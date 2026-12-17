import type { ButtonHTMLAttributes, PropsWithChildren } from 'react';
import { cn } from '../../lib/utils';

export type ButtonVariant = 'solid' | 'primary' | 'outline' | 'orange-outline' | 'dark' | 'light' | 'quiet';

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: ButtonVariant;
}

export function Button({
  children,
  variant = 'solid',
  className = '',
  ...rest
}: PropsWithChildren<ButtonProps>) {
  const variantStyles: Record<ButtonVariant, string> = {
    solid: 'bg-brand text-white hover:bg-brand-dark border border-transparent',
    primary: 'bg-brand text-white hover:bg-brand-dark border border-transparent',
    outline: 'bg-white text-stone-700 border border-stone-300 hover:border-brand hover:text-brand',
    'orange-outline': 'bg-white text-brand border border-brand/60 hover:bg-brand-soft',
    dark: 'bg-stone-900 text-white hover:bg-stone-800 border border-transparent',
    light: 'bg-stone-100 text-stone-700 hover:bg-stone-200 border border-stone-200',
    quiet: 'bg-transparent text-stone-600 hover:bg-stone-100 border border-transparent',
  };

  return (
    <button
      className={cn(
        'inline-flex h-9 items-center justify-center gap-1.5 rounded-md px-3.5 text-[13px] font-medium transition disabled:cursor-not-allowed disabled:opacity-50 select-none cursor-pointer active:translate-y-px',
        variantStyles[variant] || variantStyles.solid,
        className
      )}
      {...rest}
    >
      {children}
    </button>
  );
}
