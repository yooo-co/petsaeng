import type { OperatorMe } from '../../api/operatorAuth'

/** 로그인한 운영자가 처음 볼 화면: 받은 권한 중 첫 메뉴 */
export function operatorHome(me: OperatorMe) {
  if (me.mustChangePassword) return '/operator/password'
  if (me.permissions.includes('business_review')) return '/operator'
  if (me.permissions.includes('place_info')) return '/operator/places'
  if (me.permissions.includes('operator_admin')) return '/operator/accounts'
  return '/operator/password'
}
