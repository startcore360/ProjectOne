import type { ReactNode } from "react";
import DesignSystemButton, {
  type ButtonProps as DesignSystemButtonProps,
} from "../../design-system/components/Button";

/**
 * @deprecated Import `Button` from `design-system/components` instead
 * (`ghost` -> `tertiary`, `md` -> `default`, `loading` -> `busy`, `fullWidth` -> `block`).
 * This is only a thin prop-name adapter kept so older imports keep working; it renders the
 * design-system Button, which is the single source for button markup and styles.
 */
export type ButtonVariant = "primary" | "secondary" | "ghost" | "danger" | "accent";
export type ButtonSize = "sm" | "md" | "lg";

export interface ButtonProps extends Omit<DesignSystemButtonProps, "variant" | "size" | "block" | "busy"> {
  variant?: ButtonVariant;
  size?: ButtonSize;
  loading?: boolean;
  fullWidth?: boolean;
  children: ReactNode;
}

const variantMap: Record<ButtonVariant, DesignSystemButtonProps["variant"]> = {
  primary: "primary",
  secondary: "secondary",
  ghost: "tertiary",
  danger: "danger",
  accent: "accent",
};

const sizeMap: Record<ButtonSize, DesignSystemButtonProps["size"]> = {
  sm: "sm",
  md: "default",
  lg: "lg",
};

export function Button({
  variant = "primary",
  size = "md",
  loading = false,
  fullWidth = false,
  children,
  ...props
}: ButtonProps) {
  return (
    <DesignSystemButton
      {...props}
      variant={variantMap[variant]}
      size={sizeMap[size]}
      busy={loading}
      block={fullWidth}
    >
      {children}
    </DesignSystemButton>
  );
}

export default Button;
