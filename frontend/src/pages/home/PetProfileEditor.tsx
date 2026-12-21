import { useNavigate } from 'react-router'
import { useEffect, useRef, useState } from 'react'
import type { SubmitEvent } from 'react'
import { Camera, PawPrint } from 'lucide-react'
import { neuterOption, notebookEndpoint, parseNeutered, petPhotoUrl, neuterOptions } from '../../api/petNotebook'
import type { Pet } from '../../api/petNotebook'
import styles from './PetNotebook.module.scss'
import { apiFetch } from '../../api/http'
import Select from '../../components/Select'

const maxPhotoBytes = 5 * 1024 * 1024

export default function PetProfileEditor({ pet, close, onSaved }: {
  pet: Pet
  close: () => void
  onSaved: (pet: Pet) => void
}) {
  const navigate = useNavigate()
  const photoInput = useRef<HTMLInputElement>(null)
  const [photo, setPhoto] = useState<File | null>(null)
  const [previewUrl, setPreviewUrl] = useState('')
  const [removePhoto, setRemovePhoto] = useState(false)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const picture = previewUrl || (!removePhoto ? petPhotoUrl(pet) : null)

  useEffect(() => {
    if (!previewUrl) return
    return () => URL.revokeObjectURL(previewUrl)
  }, [previewUrl])

  function choosePhoto(file?: File) {
    if (!file) return
    if (!['image/jpeg', 'image/png'].includes(file.type) || file.size > maxPhotoBytes) {
      setError('5MB 이하의 JPG 또는 PNG 사진을 선택해 주세요.')
      return
    }

    setPhoto(file)
    setPreviewUrl(URL.createObjectURL(file))
    setRemovePhoto(false)
    setError('')
  }

  async function save(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    if (saving) return

    const values = new FormData(event.currentTarget)
    const profile = {
      neutered: parseNeutered(values.get('neutered')),
      removePhoto,
    }
    const data = new FormData()
    data.set('profile', new Blob([JSON.stringify(profile)], { type: 'application/json' }))
    if (photo) data.set('photo', photo)

    setSaving(true)
    setError('')
    try {
      const response = await apiFetch(`${notebookEndpoint}/pets/${pet.id}/profile`, { method: 'POST', body: data })
      if (response.status === 401) {
        navigate('/', { replace: true })
        return
      }
      if (!response.ok) {
        if (response.status === 413 || response.status === 422) {
          setError('5MB 이하, 1600만 픽셀 이하의 JPG 또는 PNG 사진을 선택해 주세요.')
        } else {
          setError('프로필을 저장하지 못했어요. 입력 내용을 확인해 주세요.')
        }
        return
      }
      // 저장해도 편집 칸은 그대로 두고, 버튼이 '저장 중'에서 '저장'으로 돌아오는 것으로 끝났음을 알린다.
      onSaved(await response.json())
      setPhoto(null)
      setPreviewUrl('')
      setRemovePhoto(false)
    } catch {
      setError('프로필을 저장할 수 없어요. 잠시 후 다시 시도해 주세요.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <form className={styles.editor} onSubmit={save}>
      <h3>반려동물 정보 수정</h3>
      <div className={styles.profilePhotoEditor}>
        <span className={`${styles.petIcon} ${styles.profileAvatar}`}>
          {picture ? <img src={picture} alt="프로필 사진 미리보기" /> : <PawPrint size={26} aria-hidden="true" />}
        </span>
        <div>
          <input ref={photoInput} type="file" accept="image/jpeg,image/png" hidden disabled={saving}
            onChange={(event) => {
              choosePhoto(event.target.files?.[0])
              event.target.value = ''
            }} />
          <div className={styles.photoActions}>
            <button type="button" disabled={saving} onClick={() => photoInput.current?.click()}
              aria-describedby="pet-photo-hint">
              <Camera size={17} aria-hidden="true" /> {picture ? '사진 변경' : '사진 올리기'}
            </button>
            {picture && <button className={styles.removePhoto} type="button" disabled={saving} onClick={() => {
              setPhoto(null)
              setPreviewUrl('')
              setRemovePhoto(true)
              setError('')
            }}>사진 삭제</button>}
          </div>
          <p id="pet-photo-hint" className={styles.photoHint}>JPG, PNG · 최대 5MB</p>
        </div>
      </div>
      <label>중성화 여부<Select name="neutered" options={neuterOptions} defaultValue={neuterOption(pet.neutered)} /></label>
      <div className={styles.buttons}>
        <button type="button" onClick={close} disabled={saving}>닫기</button>
        <button className={styles.primary} type="submit" disabled={saving}>{saving ? '저장 중' : '저장'}</button>
      </div>
      {error && <p className={styles.error} role="alert">{error}</p>}
    </form>
  )
}
