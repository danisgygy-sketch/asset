import { config } from '../../config.js';
import { postJson } from '../http.js';
import { rejectsTemperature, type CompleteRequest, type CompleteResponse, type LLMTransport } from '../llmAdapter.js';
import { ProviderError } from '../types.js';

const retries = () => config.limits.maxRetries;

/** OpenAI Chat Completions API: POST {base}/chat/completions */
export class OpenAITransport implements LLMTransport {
  readonly provider = 'openai' as const; readonly label = 'OpenAI';
  hasKey() { return !!config.providers.openai.apiKey; }
  async complete(r: CompleteRequest): Promise<CompleteResponse> {
    const send = (withTemp: boolean) => postJson<any>({
      url: `${config.providers.openai.baseUrl}/chat/completions`,
      headers: { authorization: `Bearer ${config.providers.openai.apiKey}` },
      body: {
        model: r.modelId,
        messages: [{ role: 'system', content: r.system }, { role: 'user', content: r.user }],
        max_completion_tokens: r.maxTokens,
        ...(withTemp && r.temperature !== undefined ? { temperature: r.temperature } : {}),
      },
      timeoutMs: r.timeoutMs, signal: r.signal, maxRetries: retries(),
    });
    let j: any;
    try { j = await send(true); } catch (e) { if (r.temperature !== undefined && rejectsTemperature(e)) j = await send(false); else throw e; }
    return { text: j?.choices?.[0]?.message?.content ?? '', usage: { inputTokens: j?.usage?.prompt_tokens, outputTokens: j?.usage?.completion_tokens } };
  }
}

/** DeepSeek API (kompatibel OpenAI): POST {base}/chat/completions */
export class DeepSeekTransport implements LLMTransport {
  readonly provider = 'deepseek' as const; readonly label = 'DeepSeek';
  hasKey() { return !!config.providers.deepseek.apiKey; }
  async complete(r: CompleteRequest): Promise<CompleteResponse> {
    const j = await postJson<any>({
      url: `${config.providers.deepseek.baseUrl}/chat/completions`,
      headers: { authorization: `Bearer ${config.providers.deepseek.apiKey}` },
      body: {
        model: r.modelId,
        messages: [{ role: 'system', content: r.system }, { role: 'user', content: r.user }],
        max_tokens: r.maxTokens, stream: false,
        ...(r.temperature !== undefined ? { temperature: r.temperature } : {}),
      },
      timeoutMs: r.timeoutMs, signal: r.signal, maxRetries: retries(),
    });
    return { text: j?.choices?.[0]?.message?.content ?? '', usage: { inputTokens: j?.usage?.prompt_tokens, outputTokens: j?.usage?.completion_tokens } };
  }
}

/** Anthropic Messages API: POST {base}/v1/messages (base = host saja, mis. https://api.anthropic.com) */
export class AnthropicTransport implements LLMTransport {
  readonly provider = 'anthropic' as const; readonly label = 'Anthropic';
  hasKey() { return !!config.providers.anthropic.apiKey; }
  async complete(r: CompleteRequest): Promise<CompleteResponse> {
    const send = (withTemp: boolean) => postJson<any>({
      url: `${config.providers.anthropic.baseUrl}/v1/messages`,
      headers: { 'x-api-key': config.providers.anthropic.apiKey, 'anthropic-version': '2023-06-01' },
      body: {
        model: r.modelId, max_tokens: r.maxTokens, system: r.system,
        messages: [{ role: 'user', content: r.user }],
        ...(withTemp && r.temperature !== undefined ? { temperature: r.temperature } : {}),
      },
      timeoutMs: r.timeoutMs, signal: r.signal, maxRetries: retries(),
    });
    let j: any;
    try { j = await send(true); } catch (e) { if (r.temperature !== undefined && rejectsTemperature(e)) j = await send(false); else throw e; }
    const text = Array.isArray(j?.content) ? j.content.filter((b: any) => b.type === 'text').map((b: any) => b.text).join('') : '';
    return { text, usage: { inputTokens: j?.usage?.input_tokens, outputTokens: j?.usage?.output_tokens } };
  }
}

/** Google Gemini API: POST {base}/models/{model}:generateContent */
export class GeminiTransport implements LLMTransport {
  readonly provider = 'gemini' as const; readonly label = 'Google Gemini';
  hasKey() { return !!config.providers.gemini.apiKey; }
  async complete(r: CompleteRequest): Promise<CompleteResponse> {
    if (!/^[A-Za-z0-9._-]+$/.test(r.modelId)) throw new ProviderError('Model ID Gemini tidak valid');
    const j = await postJson<any>({
      url: `${config.providers.gemini.baseUrl}/models/${r.modelId}:generateContent`,
      headers: { 'x-goog-api-key': config.providers.gemini.apiKey },
      body: {
        systemInstruction: { parts: [{ text: r.system }] },
        contents: [{ role: 'user', parts: [{ text: r.user }] }],
        generationConfig: { maxOutputTokens: r.maxTokens, ...(r.temperature !== undefined ? { temperature: r.temperature } : {}) },
      },
      timeoutMs: r.timeoutMs, signal: r.signal, maxRetries: retries(),
    });
    const parts = j?.candidates?.[0]?.content?.parts;
    const text = Array.isArray(parts) ? parts.map((p: any) => p.text ?? '').join('') : '';
    if (!text && j?.promptFeedback?.blockReason) throw new ProviderError(`Diblokir oleh provider: ${j.promptFeedback.blockReason}`);
    return { text, usage: { inputTokens: j?.usageMetadata?.promptTokenCount, outputTokens: j?.usageMetadata?.candidatesTokenCount } };
  }
}
