import { useEffect, useRef, useState, type SubmitEvent } from 'react'
import { createPortal } from 'react-dom'
import { Link } from 'react-router'
import { Send, Sparkles, X } from 'lucide-react'
import { type Pet, formatDate } from '../../api/petNotebook'
import { type QuestionAnswer, askAboutPet } from '../../api/petQuestions'
import styles from './PetChat.module.scss'

const examples = ['마지막 예방접종은 언제야?', '최근 3개월 병원 방문 기록 알려 줘', '다가오는 일정 뭐 있어?']

type Exchange = { id: number; question: string; reply?: QuestionAnswer; error?: string }

let nextId = 1

/**
 * 오른쪽 아래에 떠 있는 'AI에게 물어보기'. 누르면 지금 고른 반려동물의 수첩 기록에 대해 묻는 대화창이 열린다.
 * 답 아래에 서버가 확인한 근거 기록을 카드로 보여 준다. 대화는 반려동물마다 이 화면에만 두고 저장하지 않는다.
 */
export default function PetChat({ pet }: { pet: Pet }) {
  const [open, setOpen] = useState(false)
  const [question, setQuestion] = useState('')
  const [histories, setHistories] = useState<Record<string, Exchange[]>>({})
  const [asking, setAsking] = useState(false)
  const input = useRef<HTMLInputElement>(null)
  const end = useRef<HTMLLIElement>(null)
  const history = histories[pet.id] ?? []

  // 열리면 입력 칸으로, 새 말이 붙으면 맨 아래로. Esc로 닫는다.
  useEffect(() => {
    if (!open) return
    input.current?.focus()
    const close = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setOpen(false)
    }
    document.addEventListener('keydown', close)
    return () => document.removeEventListener('keydown', close)
  }, [open])

  const lastChange = histories[pet.id]
  useEffect(() => {
    end.current?.scrollIntoView({ block: 'end' })
  }, [lastChange, open])

  function update(petId: string, exchange: Exchange) {
    setHistories((previous) => {
      const list = previous[petId] ?? []
      const exists = list.some((item) => item.id === exchange.id)
      const next = exists ? list.map((item) => item.id === exchange.id ? exchange : item) : [...list, exchange]
      return { ...previous, [petId]: next.slice(-10) }
    })
  }

  async function ask(text: string) {
    const trimmed = text.trim()
    if (!trimmed || asking) return
    const petId = pet.id
    const exchange: Exchange = { id: nextId++, question: trimmed }
    setAsking(true)
    setQuestion('')
    update(petId, exchange)
    try {
      update(petId, { ...exchange, reply: await askAboutPet(petId, trimmed) })
    } catch (failure) {
      update(petId, { ...exchange, error: failure instanceof Error ? failure.message : 'AI가 지금 답하지 못했어요.' })
    } finally {
      setAsking(false)
      input.current?.focus()
    }
  }

  function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    void ask(question)
  }

  return createPortal(
    <>
      {!open && (
        <button type="button" className={styles.launcher} onClick={() => setOpen(true)}
          aria-haspopup="dialog" aria-controls="pet-chat" aria-label="AI에게 물어보기">
          <Sparkles size={20} aria-hidden="true" /> <span>AI에게 물어보기</span>
        </button>
      )}
      {open && (
        <section id="pet-chat" className={styles.chat} role="dialog" aria-labelledby="pet-chat-title">
          <header className={styles.top}>
            <span className={styles.badge}><Sparkles size={17} aria-hidden="true" /></span>
            <div>
              <h2 id="pet-chat-title">{pet.name} 기록에 물어보기</h2>
              <small>수첩에 남긴 기록만 찾아서 알려 줘요</small>
            </div>
            <button type="button" className={styles.close} onClick={() => setOpen(false)} aria-label="닫기">
              <X size={20} aria-hidden="true" />
            </button>
          </header>

          <ol className={styles.messages} aria-live="polite">
            {history.length === 0 && (
              <li className={styles.welcome}>
                <p>{pet.name}의 예방접종, 병원 방문, 일정 같은 기록을 물어보세요.</p>
                <div className={styles.examples}>
                  {examples.map((example) => (
                    <button key={example} type="button" onClick={() => void ask(example)} disabled={asking}>
                      {example}
                    </button>
                  ))}
                </div>
              </li>
            )}
            {history.map((item) => (
              <li key={item.id} className={styles.exchange}>
                <p className={styles.question}>{item.question}</p>
                {!item.reply && !item.error && <p className={styles.pending} role="status">기록을 살펴보는 중이에요…</p>}
                {item.error && <p className={styles.error} role="alert">{item.error}</p>}
                {item.reply && (
                  <div className={styles.answer} data-found={item.reply.found || undefined}>
                    <p>{item.reply.answer}</p>
                    {item.reply.sources.length > 0 && (
                      <ul className={styles.sources} aria-label="근거 기록">
                        {item.reply.sources.map((source) => (
                          <li key={source.id}>
                            {source.date && <time dateTime={source.date}>{formatDate(source.date)}</time>}
                            <span className={styles.sourceLabel}>{source.label}</span>
                            <span>{source.title}</span>
                          </li>
                        ))}
                      </ul>
                    )}
                  </div>
                )}
              </li>
            ))}
            <li ref={end} aria-hidden="true" className={styles.end} />
          </ol>

          {/* 보내기 전에 알 수 있게 입력 칸 위에 늘 보인다. 내용을 바꾸면 개인정보처리방침 6번도 함께 고친다. */}
          <p id="pet-chat-privacy" className={styles.privacy}>
            질문하면 {pet.name}의 기록과 예약, 메모가 구글의 무료 AI로 전달돼요. 구글이 제품 개선에 쓰거나 사람이 볼 수 있으니
            이름이나 연락처는 적지 마세요. <Link to="/privacy#ai" target="_blank">자세히 보기</Link>
          </p>
          <form className={styles.form} onSubmit={submit}>
            <input ref={input} value={question} onChange={(event) => setQuestion(event.target.value)} maxLength={200}
              placeholder="예: 마지막 예방접종은 언제야?" aria-label="질문"
              aria-describedby="pet-chat-privacy" disabled={asking} />
            <button type="submit" disabled={asking || !question.trim()} aria-label="질문 보내기">
              <Send size={17} aria-hidden="true" />
            </button>
          </form>
          <p className={styles.notice}>건강에 대한 판단은 수의사와 상담해 주세요.</p>
        </section>
      )}
    </>,
    document.body,
  )
}
