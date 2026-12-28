import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { subscribeMyReservations } from '../../api/myReservationEvents'
import { speciesLabels } from '../../api/petNotebook'
import { type TransferOffer, getTransferOffers } from '../../api/petTransfer'
import styles from './PetNotebook.module.scss'

/** 다른 보호자가 나에게 기록을 넘겨주려고 하면 수첩 위에 알린다. 누가 보냈는지는 보여 주지 않는다. */
export default function TransferOffers() {
  const [offers, setOffers] = useState<TransferOffer[]>([])
  const [version, setVersion] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    getTransferOffers(controller.signal).then(async (response) => {
      if (response.ok) setOffers(await response.json())
    }).catch(() => {})
    return () => controller.abort()
  }, [version])

  // 화면을 보는 동안 새로 오거나 보낸 사람이 취소하면 바로 맞춘다.
  useEffect(() => subscribeMyReservations((type) => {
    if (type === 'transfer') setVersion((previous) => previous + 1)
  }), [])

  return offers.map(({ id, name, species }) => (
    <p key={id} className={styles.transferOffer} role="status">
      <span>다른 보호자가 {speciesLabels[species] ?? '반려동물'} ‘{name}’의 기록을 넘겨주려고 해요.</span>
      <Link to={`/pet-transfer?offer=${id}`}>받아 보기</Link>
    </p>
  ))
}
