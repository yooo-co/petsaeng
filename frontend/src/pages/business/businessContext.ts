import { useOutletContext } from 'react-router'
import type { MyBusiness } from '../../api/businessHome'
import { type ReservationSummary, reservationKinds } from '../../api/reservations'

export type BusinessContext = {
  business: MyBusiness
  /** 예약 요약. 아직 불러오지 못했거나 예약을 받지 않는 업종이면 null */
  summary: ReservationSummary | null
  /** 마지막으로 요약을 불러오지 못했는지 */
  summaryFailed: boolean
  /** 확인을 기다리는 신규 예약 요청 수 */
  newRequests: number
  /** 확인을 기다리는 변경 요청 수 */
  changeRequests: number
  /** 최근 하루 동안 보호자가 취소한 예약 수 */
  recentCancels: number
  /** 예약을 처리한 뒤 메뉴 배지를 다시 센다 */
  refreshSummary: () => void
  /** 요약을 다시 셀 때마다 바뀐다. 예약 목록도 이걸 보고 함께 새로 불러온다 */
  summaryVersion: number
  /** 업체 연락처를 바꾼 뒤 새 정보로 바꿔 끼운다 */
  onBusinessChanged: (business: MyBusiness) => void
}

/** 업체 화면(BusinessLayout 안)에서 지금 고른 업체 */
export function useBusiness() {
  return useOutletContext<BusinessContext>()
}

/** 예약을 받는 업종이면 그 업종. 용품점·기타는 null */
export function reservationCategory(business: MyBusiness) {
  return business.categories.find((category) => category in reservationKinds) ?? null
}
