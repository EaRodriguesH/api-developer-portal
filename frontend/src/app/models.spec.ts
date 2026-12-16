import { describe, expect, it } from 'vitest';
import { maskSecret, quotaUtilizationPercent } from './models';

describe('developer portal helpers', () => {
  it('computes bounded quota utilization percentage', () => {
    expect(quotaUtilizationPercent(25, 100)).toBe(25);
    expect(quotaUtilizationPercent(150, 100)).toBe(100);
    expect(quotaUtilizationPercent(10, 0)).toBe(0);
  });

  it('masks raw API keys safely for display', () => {
    expect(maskSecret('dpk_live_1234567890abcdef')).toBe('dpk_live...cdef');
    expect(maskSecret('short')).toBe('****');
  });
});
