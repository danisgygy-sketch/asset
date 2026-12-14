// MCP server over stdio. Owns no Muse tools itself: it lists what the app reports (ADR-005) and forwards calls.
import { Server } from '@modelcontextprotocol/sdk/server/index.js';
import { StdioServerTransport } from '@modelcontextprotocol/sdk/server/stdio.js';
import { CallToolRequestSchema, ListToolsRequestSchema } from '@modelcontextprotocol/sdk/types.js';
import { AppClient, loadConfig } from './app-client.js';

const STATUS_TOOL = {
  name: 'muse_status',
  description: 'Check whether the Muse app is reachable and paired. Call this if Muse tools are missing or failing.',
  inputSchema: { type: 'object', properties: {}, additionalProperties: false },
  annotations: { readOnlyHint: true },
};

const INSTRUCTIONS = 'Muse is a creative app on this phone with a Drawing Studio and a Creative Studio (posters). ' +
  'Start with projects_list or a create tool, read state with projects_get_state, and check your work with projects_render_preview. ' +
  'Every change is undoable; projects_undo_last_agent_transaction reverts your last call. ' +
  'To illustrate well: projects_watch to see every step; proportion and line of action come first: decide why the figure moves (what it reacts to, which moment), then draw the gesture as drawing_construct lineOfAction (a C or S curve), pick build and heads (chestTurn/hipTurn turn the rib cage and pelvis boxes apart), check lengths with drawing_measure; give offsets in heads ("waist@-0.4h,0") so they fit any size; ' +
  'drawing_construct lays a posed mannequin or turned head and names its points ' +
  '(chin, eye_left, knee_right...), draw every line yourself, stroke by stroke, with drawing_draw_stroke pen: start at a named point and move by direction, length in heads ("0.3h") and bend, ' +
  'like a hand (from "pen" carries on where the last pen line stopped); strokes, lassos and shapes can also use names ("chin", "eye_left~eye_right", "chin@0,20", "40%,30%") instead of guessing pixels; ' +
  'sketch, then ink with drawing_draw_stroke smooth+autoWeight (a few points make a clean curve); ' +
  'drawing_auto_flat colours every closed area of the line art; drawing_select (wand on the flats) + drawing_shade gives form shadows and rim light; ' +
  'put shadows on a multiply layer clipped to the flats. Send many strokes in one projects_batch (one call at a time holds a project, so the person drawing waits less; calls on other projects run side by side), pass returnPreview to see each change, ' +
  'zoom with projects_render_preview region (+ grid to read coordinates), and read exact colours and bounds with drawing_inspect.';

/** Turns an adapter reply into MCP tool-call content. */
export function toContent(reply) {
  if (!reply.ok) return { content: [{ type: 'text', text: `Error: ${reply.error}` }], isError: true };
  const result = reply.result;
  if (result && typeof result === 'object' && typeof result.imageBase64 === 'string') {
    const { imageBase64, mimeType, ...rest } = result;
    return { content: [{ type: 'image', data: imageBase64, mimeType: mimeType || 'image/png' }, { type: 'text', text: JSON.stringify(rest) }] };
  }
  const changed = reply.changed?.length ? { changed: reply.changed } : {};
  const content = [{ type: 'text', text: JSON.stringify({ ...changed, result }) }];
  // returnPreview: the picture after the change
  if (typeof reply.preview?.imageBase64 === 'string') content.push({ type: 'image', data: reply.preview.imageBase64, mimeType: reply.preview.mimeType || 'image/png' });
  return { content };
}

export function createServer(client = new AppClient(loadConfig())) {
  const server = new Server(
    { name: 'muse', version: '1.0.0' },
    { capabilities: { tools: { listChanged: true } }, instructions: INSTRUCTIONS },
  );
  let listedWithoutApp = false;
  let lastError = null;

  async function appTools() {
    const reply = await client.call('app_get_capabilities');
    if (!reply.ok) throw new Error(reply.error);
    return reply.result.tools.map((t) => ({
      name: t.name,
      description: t.description,
      inputSchema: t.inputSchema,
      annotations: { readOnlyHint: t.readOnly, destructiveHint: false },
    }));
  }

  server.setRequestHandler(ListToolsRequestSchema, async () => {
    try {
      const tools = await appTools();
      listedWithoutApp = false;
      return { tools: [STATUS_TOOL, ...tools] };
    } catch (e) {
      lastError = e.message;
      listedWithoutApp = true; // when the app comes back we tell the client to list again
      return { tools: [STATUS_TOOL] };
    }
  });

  server.setRequestHandler(CallToolRequestSchema, async (req) => {
    const { name, arguments: args = {} } = req.params;
    if (name === STATUS_TOOL.name) {
      try {
        const welcome = await client.connect();
        if (listedWithoutApp) { listedWithoutApp = false; server.sendToolListChanged().catch(() => {}); }
        return { content: [{ type: 'text', text: `Connected to Muse on 127.0.0.1:${client.port}, session ${welcome.session}${welcome.readOnly ? ', READ-ONLY mode' : ''}.` }] };
      } catch (e) {
        return { content: [{ type: 'text', text: `Not connected: ${e.message}${lastError && lastError !== e.message ? ` (earlier: ${lastError})` : ''}` }], isError: true };
      }
    }
    try {
      const reply = await client.call(name, args);
      if (listedWithoutApp) { listedWithoutApp = false; server.sendToolListChanged().catch(() => {}); }
      return toContent(reply);
    } catch (e) {
      return { content: [{ type: 'text', text: `Error: ${e.message}` }], isError: true };
    }
  });

  return server;
}

export async function runStdio() {
  const server = createServer();
  await server.connect(new StdioServerTransport());
}
