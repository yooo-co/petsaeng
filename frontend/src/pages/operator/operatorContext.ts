import { createContext, useContext } from 'react'
import type { OperatorMe } from '../../api/operatorAuth'

export const OperatorContext = createContext<OperatorMe | null>(null)

/** 운영자 콘솔 안에서 로그인한 운영자 정보 */
export function useOperator() {
  return useContext(OperatorContext)
}
