import { useEffect, useState } from 'react'
import { PawPrint } from 'lucide-react'
import { formatDate, neuterLabels, neuterOption, sexLabels } from '../../api/petNotebook'
import {
  type SharedPet, careNoteLabel, formatAge, getSharedPet, recordLabel, shareItems, sharedPetPhotoUrl,
} from '../../api/petSharing'
import type { Reservation } from '../../api/reservations'
import { speciesLabel } from '../../api/species'
import Modal from '../../components/Modal'
import styles from './SharedPet.module.scss'

/** 보호자가 보여 주기로 한 반려동물 정보. 볼 수 없는 예약이면 버튼도 없다. 볼 수 있는지는 서버가 볼 때마다 다시 확인한다. */
export default function SharedPetButton({ reservation }: { reservation: Reservation }) {
  const [open, setOpen] = useState(false)
  if (!reservation.petInfo || reservation.petInfo === 'none') return null
  return (
    <>
      <button type="button" className={styles.open} aria-haspopup="dialog" onClick={() => setOpen(true)}>
        <PawPrint size={15} aria-hidden="true" /> 반려동물 정보 보기
      </button>
      <Modal open={open} title={`${reservation.petName} 정보`} onClose={() => setOpen(false)}>
        {open && <SharedPetInfo reservation={reservation} />}
        <div className={styles.actions}><button type="button" onClick={() => setOpen(false)}>닫기</button></div>
      </Modal>
    </>
  )
}

function SharedPetInfo({ reservation }: { reservation: Reservation }) {
  const [pet, setPet] = useState<SharedPet | null>(null)
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    getSharedPet(reservation, controller.signal).then(setPet).catch((failure) => {
      if (!controller.signal.aborted) {
        setError(failure instanceof Error ? failure.message : '반려동물 정보를 불러오지 못했어요.')
      }
    })
    return () => controller.abort()
  }, [reservation])

  if (error) return <p role="alert" className={styles.note}>{error}</p>
  if (!pet) return <p role="status" className={styles.note}>불러오는 중이에요.</p>

  const full = pet.level === 'full'
  const facts = [
    pet.breed ?? speciesLabel(pet.species, null),
    pet.sex && sexLabels[pet.sex],
    full && pet.items.includes('profile') && (pet.neutered === null ? '중성화 확인 필요' : neuterLabels[neuterOption(pet.neutered)]),
  ].filter(Boolean).join(' · ')
  const notesShared = pet.items.some((item) => ['allergy', 'health', 'behavior', 'care_other'].includes(item))
  const recordsShared = pet.items.some((item) => ['vaccine', 'medical', 'daily'].includes(item))

  return (
    <div className={styles.info}>
      <div className={styles.profile}>
        <span className={styles.photo}>
          {pet.photo ? <img src={sharedPetPhotoUrl(reservation)} alt="" /> : <PawPrint size={26} aria-hidden="true" />}
        </span>
        <div>
          <strong>{pet.name}</strong>
          <p>{facts}</p>
          {pet.ageMonths !== null && (
            <p>{formatAge(pet.ageMonths)}{pet.birthDate && ` (${formatDate(pet.birthDate)})`}</p>
          )}
          {pet.registrationNumber && <p>등록번호 {pet.registrationNumber}</p>}
        </div>
      </div>
      {full ? (
        <>
          {notesShared && (
            <section>
              <h3>특이사항</h3>
              {pet.careNotes.length ? (
                <ul className={styles.notes}>
                  {pet.careNotes.map((note, index) => (
                    <li key={index}>
                      <span data-kind={note.category}>{careNoteLabel(note.category)}</span>
                      <p>{note.content}</p>
                    </li>
                  ))}
                </ul>
              ) : <p className={styles.note}>적어 둔 특이사항이 없어요.</p>}
            </section>
          )}
          {recordsShared && (
            <section>
              <h3>기록</h3>
              {pet.records.length ? (
                <ul className={styles.records}>
                  {pet.records.map((record, index) => (
                    <li key={index}>
                      <time dateTime={record.date}>{formatDate(record.date)}</time>
                      <div>
                        <strong>{record.title}</strong> <small>{recordLabel(record.category)}</small>
                        {record.notes && <p>{record.notes}</p>}
                      </div>
                    </li>
                  ))}
                </ul>
              ) : <p className={styles.note}>남긴 기록이 없어요.</p>}
            </section>
          )}
          <p className={styles.note}>
            보호자가 직접 적은 내용이라 진료 기록과 다를 수 있어요.
            {pet.until && ` ${formatDate(pet.until)}까지 볼 수 있어요.`}
          </p>
        </>
      ) : (
        <p className={styles.note}>
          예약을 확정하면 보호자가 고른 정보를 볼 수 있어요:{' '}
          {shareItems.filter((item) => pet.items.includes(item.value)).map((item) => item.label).join(', ')}
        </p>
      )}
    </div>
  )
}
