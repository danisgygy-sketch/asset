# Kanvas

Aplikasi gambar + desain berbasis layer (ala Ibis Paint × Canva) yang bisa dikendalikan AI lewat MCP.
Tanpa dependency: cukup Node 18+ dan browser.

## Jalankan

**Dengan AI (Claude Code, Claude Desktop, atau klien MCP lain):** daftarkan server ini.
Di repo ini `.mcp.json` sudah disiapkan. Untuk klien lain:

```json
{ "mcpServers": { "kanvas": { "command": "node", "args": ["/path/ke/studio/server.js"] } } }
```

Setelah klien menyalakan server, buka **http://localhost:7777**. Label kanan atas berubah jadi "AI: terhubung".

**Tanpa AI:** `node studio/server.js`, lalu buka http://localhost:7777.

Port bisa diganti dengan env `PORT`.

## Fitur

- Layer raster (kuas peka tekanan stylus, penghapus), teks, kotak, elips
- Opasitas, 16 blend mode, urutan layer, sembunyikan/tampilkan
- Impor gambar, ukuran dan warna latar kanvas, ekspor PNG
- Simpan/buka proyek (`.kanvas.json`)
- Undo/redo bersama: langkah AI juga bisa di-undo dari UI (Ctrl+Z)

## Tool MCP

`get_document`, `set_canvas`, `add_layer`, `update_layer`, `delete_layer`, `reorder_layer`,
`draw_stroke`, `fill_layer`, `clear_layer`, `export_png` (mengembalikan gambar supaya AI bisa melihat hasilnya), `undo`, `redo`.

## Cara kerjanya

```
Klien AI ──stdio/MCP──> server.js ──SSE──> tab browser (web/app.js)
                                  <──POST /result──
```

UI dan AI memanggil fungsi `commands` yang sama di `web/app.js`, jadi keduanya mengedit dokumen yang sama.
Server hanya menerima koneksi dari localhost.

## Tes

`node studio/test.js` (butuh Playwright + Chromium).
