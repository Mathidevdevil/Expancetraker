import React from 'react';
import * as Icons from 'lucide-react';
import { CATEGORY_SWATCH_COLORS } from '@/lib/themes';

interface CategoryIconProps {
  name?: string;
  icon?: string;
  color?: string;
  className?: string;
  size?: number;
}

export function CategoryIcon({ name, icon, color, className = 'w-5 h-5', size }: CategoryIconProps) {
  const iconName = icon || name || 'Tag';

  const formattedName = iconName
    .replace(/[^a-zA-Z0-9]/g, '')
    .trim();

  // @ts-ignore
  const IconComponent = Icons[iconName] || Icons[formattedName] || Icons.Tag;

  return (
    <div
      className={`inline-flex items-center justify-center rounded-xl p-2 transition-transform ${className}`}
      style={{
        backgroundColor: color ? `${color}20` : 'rgb(var(--c-primary) / 0.14)',
        color: color || 'rgb(var(--c-primary))',
      }}
    >
      <IconComponent size={size || 18} />
    </div>
  );
}

export const AVAILABLE_ICONS = [
  'Utensils',
  'Car',
  'ShoppingBag',
  'Film',
  'Zap',
  'HeartPulse',
  'Plane',
  'ShoppingCart',
  'GraduationCap',
  'Briefcase',
  'TrendingUp',
  'Laptop',
  'Gift',
  'Coffee',
  'Home',
  'Fuel',
  'Phone',
  'Book',
  'Smile',
];

export const PALETTE_COLORS = [...CATEGORY_SWATCH_COLORS];
