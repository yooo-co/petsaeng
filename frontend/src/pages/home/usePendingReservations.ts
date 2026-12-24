import { isActive, isProposal } from '../../api/reservations'
import useMyReservations from './useMyReservations'

/** 병원이 시각을 바꿔 내 수락을 기다리는 예약 수(메뉴에 알림으로). 업체가 처리하면 바로 다시 센다(SSE). */
export default function usePendingReservations() {
  const { items } = useMyReservations()
  return items?.filter((item) => isProposal(item) && isActive(item)).length ?? 0
}
