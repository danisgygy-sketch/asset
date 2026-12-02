using System.Collections.Generic;
using System.Linq;
using UnityEngine;
using UnityEngine.UI;

namespace SF
{
    // The "what should I do now" line (replaces a tutorial: it reads the real game state and names the next useful step)
    // and the celebration card with confetti for launches and records.
    public static class Guide
    {
        public static string Next(GameState S)
        {
            if (S == null) return "";
            if (S.cash < 0) return "Cash is negative: take a loan or cut costs (Company > Finance)";
            if (S.projects.Count == 0 && S.techs.Count == 0 && S.products.Count == 0) return "Start a research project (Research tab) to unlock better parts";
            if (S.products.Count == 0) return "Design your first product (Products tab > New product)";
            foreach (var p in S.products) if (p.state == (int)PState.Testing) return "Run QA on " + p.name + ", then launch it";
            if (S.products.Exists(p => p.state == (int)PState.Developing)) return "A product is in development: press play to move time forward";
            if (!S.products.Exists(p => p.state == (int)PState.OnMarket)) return "Pick a finished product and launch it with a campaign";
            if (S.net.camps.Exists(c => c.owner == -1 && c.kind == 0)) return "Netizens are boycotting you: Market > Pulse > Open AMA or apology";
            if (S.products.Exists(p => p.state == (int)PState.OnMarket && p.shortfall > p.lastSold * .3f && p.lastSold > 0)) return "Demand beats supply: expand Manufacturing";
            if (S.cash < 300000) return "Cash is thin: raise prices, launch a hit, or borrow";
            int g = Goals.Next(S); return g >= 0 ? "Goal: " + Goals.Name[g] : "Every goal done: keep growing";
        }

        // December: one line that sums up the year (revenue, best seller, biggest rival)
        public static void YearReview(GameState S)
        {
            if (Game.Month < 11) return; float rev = Game.YearRevenue(S); var best = S.products.Where(p => p.state == (int)PState.OnMarket).OrderByDescending(p => p.lastRevenue).FirstOrDefault(); var rival = S.comps.Where(Corp.Alive).OrderByDescending(c => c.share).FirstOrDefault();
            Game.Celebrate("YEAR " + (2026 + Game.Month / 12) + " IN REVIEW", Game.Money(rev) + " revenue" + (best != null ? " · best seller " + best.name : "") + (rival != null ? " · top rival " + rival.name : ""));
        }
        static RectTransform card, dim; static Text title, sub; static float t; static readonly List<RectTransform> bits = new List<RectTransform>(); static readonly List<Vector3> vel = new List<Vector3>();
        public static void Build(RectTransform root)
        {
            dim = U.Img(root, new Color(0, 0, 0, .0f), false).rectTransform; U.Fill(dim); dim.GetComponent<Image>().raycastTarget = false;
            card = U.Img(dim, new Color(U.Panel.r, U.Panel.g, U.Panel.b, .97f)).rectTransform; card.anchorMin = card.anchorMax = new Vector2(.5f, .55f); card.sizeDelta = new Vector2(900, 330);
            var ol = card.gameObject.AddComponent<Outline>(); ol.effectColor = U.Ghost(.25f); ol.effectDistance = new Vector2(2, -2);
            title = U.T(card, "", 76, U.Accent, TextAnchor.MiddleCenter, FontStyle.Bold); title.rectTransform.anchorMin = new Vector2(0, .45f); title.rectTransform.anchorMax = Vector2.one; title.rectTransform.offsetMin = title.rectTransform.offsetMax = Vector2.zero;
            sub = U.T(card, "", 40, W.White, TextAnchor.MiddleCenter); sub.rectTransform.anchorMin = Vector2.zero; sub.rectTransform.anchorMax = new Vector2(1, .5f); sub.rectTransform.offsetMin = sub.rectTransform.offsetMax = Vector2.zero;
            dim.gameObject.SetActive(false);
        }
        public static void Show(string head, string text)
        {
            if (dim == null) return; title.text = head; sub.text = text; t = 3.4f; if (Campus.I != null) Campus.I.Celebrate(); dim.gameObject.SetActive(true); dim.SetAsLastSibling(); Sfx.Play("stinger");
            foreach (var b in bits) if (b != null) Object.Destroy(b.gameObject); bits.Clear(); vel.Clear(); var cols = new[] { U.Accent, U.Good, U.Warn, U.Bad, W.Yellow, new Color(.55f, .45f, .9f) };
            for (int i = 0; i < 70; i++)
            {
                var c = U.Img(dim, cols[i % cols.Length], false).rectTransform; c.sizeDelta = new Vector2(Random.Range(14, 26), Random.Range(24, 40)); c.anchorMin = c.anchorMax = new Vector2(.5f, .55f); c.anchoredPosition = new Vector2(Random.Range(-300, 300), 100);
                c.GetComponent<Image>().raycastTarget = false; c.localRotation = Quaternion.Euler(0, 0, Random.Range(0, 360)); bits.Add(c); vel.Add(new Vector3(Random.Range(-500, 500), Random.Range(500, 1100), Random.Range(-300, 300)));
            }
        }
        public static string State() { return dim == null ? "no dim" : "active=" + dim.gameObject.activeSelf + " t=" + t + " bits=" + bits.Count + " card=" + card.anchoredPosition + " scale=" + card.localScale + " rect=" + card.rect + " parent=" + dim.parent.name + " sib=" + dim.GetSiblingIndex() + "/" + dim.parent.childCount; }
        public static void Tick(float dt)
        {
            if (dim == null || !dim.gameObject.activeSelf) return; dt = Mathf.Min(dt, .05f); t -= dt;   // a slow frame must not skip the celebration
            for (int i = 0; i < bits.Count; i++) { var v = vel[i]; v.y -= 1600f * dt; vel[i] = v; bits[i].anchoredPosition += new Vector2(v.x, v.y) * dt; bits[i].Rotate(0, 0, v.z * dt); }
            card.localScale = Vector3.one * Mathf.Lerp(card.localScale.x, 1f, 1f - Mathf.Exp(-dt * 14f)); if (t > 3.2f) card.localScale = Vector3.one * .6f;
            if (t <= 0) { dim.gameObject.SetActive(false); foreach (var b in bits) if (b != null) Object.Destroy(b.gameObject); bits.Clear(); vel.Clear(); }
        }
    }
}
