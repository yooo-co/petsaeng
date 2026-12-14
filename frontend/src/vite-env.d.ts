/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** 카카오디벨로퍼스 앱의 JavaScript 키. frontend/.env.local에 넣는다. */
  readonly VITE_KAKAO_JS_KEY?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
