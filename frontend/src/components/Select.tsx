import { useRef, useState } from 'react'
import * as RadixSelect from '@radix-ui/react-select'
import { Check, ChevronDown, ChevronUp } from 'lucide-react'
import styles from './Select.module.scss'

/** disabled: 보이지만 고를 수 없는 항목(예: 마감된 시각) */
type SelectOption = { value: string; label: string; hint?: string; disabled?: boolean }

type Props = {
  options: SelectOption[]
  /** 화면에 보이는 <label>로 감싸지 않을 때 스크린리더가 읽을 이름 */
  label?: string
  placeholder?: string
  /** 상태로 관리할 때 */
  value?: string
  onChange?: (value: string) => void
  /** 폼(FormData)으로 보낼 때. name이 있으면 숨은 기본 select가 같이 만들어져 값이 제출된다. */
  name?: string
  defaultValue?: string
  disabled?: boolean
}

/**
 * 앱 전체에서 쓰는 드롭다운. 브라우저 기본 select 대신 쓴다.
 * 목록이 항상 버튼 바로 아래에 열리고 화면 디자인을 따른다. 키보드 조작·스크린리더 읽기는 Radix UI가 맡는다.
 * 항목 값으로 빈 문자열('')은 쓸 수 없다. value가 ''이면 placeholder를 보여 준다.
 */
export default function Select({ options, label, placeholder, value, onChange, name, defaultValue, disabled }: Props) {
  const trigger = useRef<HTMLButtonElement>(null)
  // <dialog> 모달은 화면 맨 위 층(top layer)에 그려져서, 목록을 body에 붙이면 모달 뒤로 숨는다.
  // 모달 안에서 열릴 때는 그 모달 안에 붙인다.
  const [container, setContainer] = useState<HTMLElement | null>(null)
  const [open, setOpen] = useState(false)
  // 터치로 버튼을 다시 누르면 "바깥 누름"으로 닫힌 뒤, 같은 터치의 클릭이 목록을 또 연다.
  // 버튼을 눌러 닫은 직후의 열기는 무시한다.
  const closedByTriggerAt = useRef(-Infinity)

  function changeOpen(next: boolean) {
    if (next && performance.now() - closedByTriggerAt.current < 400) return
    if (next) setContainer(trigger.current?.closest('dialog') ?? null)
    setOpen(next)
  }

  function isOnTrigger(event: PointerEvent) {
    const box = trigger.current?.getBoundingClientRect()
    return !!box && event.clientX >= box.left && event.clientX <= box.right
      && event.clientY >= box.top && event.clientY <= box.bottom
  }

  return (
    <RadixSelect.Root value={value} defaultValue={defaultValue} onValueChange={onChange} name={name}
      disabled={disabled} open={open} onOpenChange={changeOpen}>
      <RadixSelect.Trigger ref={trigger} className={styles.trigger} aria-label={label}>
        <RadixSelect.Value placeholder={placeholder} />
        <RadixSelect.Icon className={styles.icon}><ChevronDown size={16} aria-hidden="true" /></RadixSelect.Icon>
      </RadixSelect.Trigger>
      <RadixSelect.Portal container={container ?? undefined}>
        <RadixSelect.Content className={styles.content} position="popper" sideOffset={6} collisionPadding={12}
          onPointerDownOutside={(event) => {
            if (isOnTrigger(event.detail.originalEvent)) closedByTriggerAt.current = performance.now()
          }}>
          <RadixSelect.ScrollUpButton className={styles.scrollButton}>
            <ChevronUp size={16} aria-hidden="true" />
          </RadixSelect.ScrollUpButton>
          <RadixSelect.Viewport className={styles.viewport}>
            {options.map((option) => (
              <RadixSelect.Item key={option.value} value={option.value} className={styles.item}
                disabled={option.disabled}>
                <RadixSelect.ItemText>{option.label}</RadixSelect.ItemText>
                {option.hint && <span className={styles.hint}>{option.hint}</span>}
                <RadixSelect.ItemIndicator className={styles.indicator}>
                  <Check size={15} aria-hidden="true" />
                </RadixSelect.ItemIndicator>
              </RadixSelect.Item>
            ))}
          </RadixSelect.Viewport>
          <RadixSelect.ScrollDownButton className={styles.scrollButton}>
            <ChevronDown size={16} aria-hidden="true" />
          </RadixSelect.ScrollDownButton>
        </RadixSelect.Content>
      </RadixSelect.Portal>
    </RadixSelect.Root>
  )
}
