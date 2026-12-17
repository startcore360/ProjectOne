import { Link, type LinkProps } from "react-router-dom";

type ButtonLinkProps = LinkProps & { variant?: "primary" | "secondary" | "tertiary"; size?: "sm" | "default" };

// Literal class names on purpose: Tailwind drops component rules whose class it cannot find as a
// plain string in the source (same reason design-system/Button writes them out in full).
const VARIANT: Record<NonNullable<ButtonLinkProps["variant"]>, string> = {
  primary: "eds-button--primary",
  secondary: "eds-button--secondary",
  tertiary: "eds-button--tertiary",
};

/**
 * A router link that looks like a design-system Button. Use it when the action is "go to another
 * page". Keeps the one button look without a hand-written `eds-button` class on a Link.
 * (Suggested for design-system/: this belongs next to Button; kept here until it is promoted.)
 */
export function ButtonLink({ variant = "secondary", size = "sm", className, ...rest }: ButtonLinkProps) {
  const classes = ["eds-button", VARIANT[variant], size === "sm" && "eds-button--sm", className].filter(Boolean).join(" ");
  return <Link className={classes} {...rest} />;
}
