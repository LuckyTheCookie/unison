import type { SmartKind } from "../smart";
import type { IconName } from "./icons";
import type { ShapeName } from "./shapes";

/** Le symbole et la forme de chaque playlist intelligente. */
export const SMART_LOOK: Record<SmartKind, { icon: IconName; shape: ShapeName }> = {
  month: { icon: "local_fire_department", shape: "sunny" },
  forgotten: { icon: "history", shape: "cookie6" },
  discoveries: { icon: "auto_awesome", shape: "verySunny" },
  classics: { icon: "star", shape: "cookie9" },
  night: { icon: "bedtime", shape: "clover4" },
  unplayed: { icon: "headphones", shape: "pentagon" },
};
