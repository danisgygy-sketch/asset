import { defineConfig } from 'vitest/config';
export default defineConfig({
  test: {
    env: {
      OPENAI_API_KEY: 'test-openai-KEY-0000', GEMINI_API_KEY: 'test-gemini-KEY-0000', ANTHROPIC_API_KEY: 'test-anthropic-KEY-0000', DEEPSEEK_API_KEY: 'test-deepseek-KEY-0000',
      OPENAI_MODEL: 'test-openai-model', GEMINI_MODEL: 'test-gemini-model', ANTHROPIC_MODEL: 'test-claude-model', DEEPSEEK_MODEL: 'test-deepseek-model',
      AI_MAX_RETRIES: '1', OPENAI_BASE_URL: '', GEMINI_BASE_URL: '', ANTHROPIC_BASE_URL: '', DEEPSEEK_BASE_URL: '', DATA_DIR: '/tmp/arena-test-unused',
    },
    testTimeout: 30_000,
  },
});
