import { useKakaoLoader } from 'react-kakao-maps-sdk'

const appkey = import.meta.env.VITE_KAKAO_JS_KEY ?? ''

/** 키가 없으면 지도 대신 안내 문구를 보여 줄 수 있도록 미리 확인한다. */
export const kakaoMapConfigured = appkey.length > 0

/**
 * 카카오맵 SDK를 한 번만 불러온다. 지도를 쓰는 화면에서 호출한다.
 * services: 주소·장소 검색, clusterer: 마커 묶음
 */
export function useKakaoMap() {
  const [loading, error] = useKakaoLoader({ appkey, libraries: ['services', 'clusterer'] })
  return { loading, error }
}
