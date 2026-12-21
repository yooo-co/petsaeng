import { useState, type SubmitEvent } from 'react'
import { Send, Sparkles } from 'lucide-react'
import type { Pet } from '../../api/petNotebook'
import { formatDate } from '../../api/petNotebook'
import { type QuestionAnswer, askAboutPet } from '../../api/petQuestions'
import styles from './PetNotebook.module.scss'

const examples = ['마지막 예방접종은 언제야?', '최근 3개월 병원 방문 기록 알려 줘', '다가오는 일정 뭐 있어?']

type Exchange = { question: string; reply?: QuestionAnswer; error?: string }

/**
 * 수첩 기록에 대해 AI에게 묻기. 답 아래에 근거가 된 기록을 카드로 보여 준다.
 * 대화는 이 화면에만 두고 저장하지 않는다(반려동물을 바꾸면 새로 시작).
 */
export default function PetQuestions({ pet }: { pet: Pet }) {
  const [question, setQuestion] = useState('')
  const [history, setHistory] = useState<Exchange[]>([])
  const [asking, setAsking] = useState(false)

  async function ask(text: string) {
    const trimmed = text.trim()
    if (!trimmed || asking) return
    setAsking(true)
    setQuestion('')
    setHistory((previous) => [{ question: trimmed }, ...previous].slice(0, 5))
    let result: Exchange
    try {
      result = { question: trimmed, reply: await askAboutPet(pet.id, trimmed) }
    } catch (failure) {
      result = { question: trimmed, error: failure instanceof Error ? failure.message : 'AI가 지금 답하지 못했어요.' }
    }
    setHistory((previous) => [result, ...previous.slice(1)])
    setAsking(false)
  }

  function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    void ask(question)
  }

  return (
    <section className={`${styles.panel} ${styles.askPanel}`} aria-labelledby="notebook-ask">
      <div className={styles.sectionHeading}>
        <h2 id="notebook-ask"><Sparkles size={19} aria-hidden="true" /> {pet.name} 기록에 물어보기</h2>
      </div>
      <form className={styles.askForm} onSubmit={submit}>
        <input value={question} onChange={(event) => setQuestion(event.target.value)} maxLength={200}
          placeholder="예: 마지막 예방접종은 언제야?" aria-label="질문" disabled={asking} />
        <button type="submit" disabled={asking || !question.trim()} aria-label="질문 보내기">
          <Send size={17} aria-hidden="true" />
        </button>
      </form>
      {history.length === 0 && (
        <div className={styles.askExamples}>
          {examples.map((example) => (
            <button key={example} type="button" onClick={() => void ask(example)} disabled={asking}>{example}</button>
          ))}
        </div>
      )}
      <ol className={styles.askHistory} aria-live="polite">
        {history.map((item, index) => (
          <li key={`${history.length - index}`}>
            <p className={styles.askQuestion}>{item.question}</p>
            {!item.reply && !item.error && <p className={styles.askPending} role="status">기록을 살펴보는 중이에요…</p>}
            {item.error && <p className={styles.error} role="alert">{item.error}</p>}
            {item.reply && (
              <div className={styles.askAnswer} data-found={item.reply.found || undefined}>
                <p>{item.reply.answer}</p>
                {item.reply.sources.length > 0 && (
                  <ul className={styles.askSources} aria-label="근거 기록">
                    {item.reply.sources.map((source) => (
                      <li key={source.id}>
                        {source.date && <time dateTime={source.date}>{formatDate(source.date)}</time>}
                        <span className={styles.askSourceLabel}>{source.label}</span>
                        <span>{source.title}</span>
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            )}
          </li>
        ))}
      </ol>
      <p className={styles.askNotice}>
        수첩에 남긴 기록만 찾아서 알려 줘요. 건강에 대한 판단은 수의사와 상담해 주세요.
      </p>
    </section>
  )
}
