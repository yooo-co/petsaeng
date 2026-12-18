import { Loader, useKakaoLoader } from 'react-kakao-maps-sdk'

const appkey = import.meta.env.VITE_KAKAO_JS_KEY ?? ''
/** SDK는 한 번만, 늘 같은 옵션으로 불러야 한다(다르면 Loader가 오류를 낸다). */
const loaderOptions = { appkey, libraries: ['services', 'clusterer'] as ('services' | 'clusterer')[] }

/** 키가 없으면 지도 대신 안내 문구를 보여 줄 수 있도록 미리 확인한다. */
export const kakaoMapConfigured = appkey.length > 0

/**
 * 카카오맵 SDK를 한 번만 불러온다. 지도를 쓰는 화면에서 호출한다.
 * services: 주소·장소 검색, clusterer: 마커 묶음
 */
export function useKakaoMap() {
  const [loading, error] = useKakaoLoader(loaderOptions)
  return { loading, error }
}

/**
 * 주소로 좌표를 찾는다. 못 찾으면 null.
 * "서울 마포구 월드컵북로 400 1층"처럼 뒤에 층·호수가 붙어 있으면 찾지 못하므로 뒤에서부터 한 덩어리씩 떼며 다시 찾는다.
 */
export async function geocodeAddress(address: string): Promise<{ latitude: number; longitude: number } | null> {
  if (!kakaoMapConfigured) return null
  try {
    await new Loader(loaderOptions).load()
  } catch {
    return null
  }
  const geocoder = new kakao.maps.services.Geocoder()
  const search = (query: string) => new Promise<{ latitude: number; longitude: number } | null>((resolve) => {
    geocoder.addressSearch(query, (result, status) => {
      const first = result[0]
      resolve(status === kakao.maps.services.Status.OK && first
        ? { latitude: Number(first.y), longitude: Number(first.x) } : null)
    })
  })
  let query = address.replace(/\s*\([^)]*\)\s*$/, '').trim()
  for (let attempt = 0; attempt < 4 && query; attempt++) {
    const found = await search(query)
    if (found) return found
    query = query.replace(/[\s,]*[^\s,]+$/, '').trim()
  }
  return null
}
