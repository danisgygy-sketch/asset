using System;
using System.Collections.Generic;
using UnityEngine;

namespace SF
{
    public enum Domain { Fabrication, Architecture, Memory, Display, Power, Thermal, Optics, Software }
    public enum P { Perf, Eff, Dens, Band, Therm, Rel }
    public enum Cat { CPU, GPU, RAM, Storage, Battery, Board, Phone, Laptop, OS }
    public enum Seg { Budget, Main, Premium, Enthusiast }
    public enum Dept { RnD, Engineering, Production, Marketing }
    public enum PState { Developing, Testing, Ready, OnMarket, Retired }
    public enum Approach { Theory, Prototype, Reverse, Academic, Refine, AiSim }

    [Serializable] public class Technology
    {
        public int id; public string name, goal, origin; public int domain; public int gen = 1;
        public float[] fx = new float[6]; public int uses; public int month; public bool baseline;
    }

    [Serializable] public class ResearchProject
    {
        public int id; public string name, goal; public int domain, baseTech = -1, comboTech = -1, reverseComp = -1;
        public float[] w = new float[6]; public int approaches; public float risk, budget, spent, progress;
        public int months, seed; public List<int> team = new List<int>();
    }

    [Serializable] public class ResearchLog { public int month; public string name, outcome, note; public int techId = -1; public float score; }

    [Serializable] public class Employee
    {
        public int id; public string name; public int dept; public float skill; public float[] dom = new float[8];
        public float salary; public int busy = -1;
    }

    [Serializable] public class PartRef { public int pid = -1; public float tier = 0.5f; }   // pid: >=0 own product, -1 market part, -2 none

    [Serializable] public class Stats { public float perf, feat, eff, rel, cost, power, cap; public string info = ""; }

    [Serializable] public class Product
    {
        public int id; public string name; public int cat; public int owner = -1;   // owner -1 = player
        public float[] spec = new float[0]; public int[] techIds = new int[0]; public float[] fx = new float[0];
        public PartRef[] parts = new PartRef[0];
        public int state; public float progress, devCost, devMonths, defects; public int qaRounds;
        public Stats st = new Stats(); public float price; public float target; public bool outsource;
        public bool auto = true; public float shortfall; public float prevSold; public float inventory; public float lastSold, lastRevenue, lastQ; public double totalSold, totalProfit;
        public List<int> feats = new List<int>(); public int bornMonth, launchMonth, seeded, ai; public float hype; public bool reviewed, aiShown; public Look look = new Look(); public float rating; public int nrev;   // user stars 1-5 (0 = none yet), review count   // ai: 0 none, 1 cloud assistant, 2 on-device model, 3 NPU
    }

    [Serializable] public class Competitor
    {
        public int id; public string name; public int arch; public float[] lvl = new float[8]; public float reach = 0.1f;
        public List<Product> products = new List<Product>(); public float[] bias = new float[6]; public float share;
        // corporate state (see Corp.cs)
        public bool mega, osLicense; public AiCo ai = new AiCo(); public float cash, debt, rev, profit, rdSpend, rdMul = 1f, cap; public int status, neg, loss, partner = -1, bornMonth, endMonth;
    }

    [Serializable] public class Deal   // supply contract (offer or active)
    {
        public int id; public string client; public int cat; public int qty, delivered; public float minPerf, price, penalty;
        public int dueMonth, kind; public bool active; public float advance;   // kind 0 OEM, 1 government tender, 2 retail chain
    }

    [Serializable] public class LicenseDeal   // kind 0: license-in offer, 1: license-out request, 2: license-out active
    {
        public int id, kind, comp, domain, techId = -1, monthsLeft; public float fee, royalty; public float[] fx = new float[6]; public string name;
    }

    [Serializable] public class Partnership { public int domain, monthsLeft; public float fee; }
    [Serializable] public class Loan { public float amount, rate; public int monthsLeft; }
    [Serializable] public class Modifier { public string key; public float value; public int monthsLeft; public bool ai; }
    [Serializable] public class Report { public int month; public float platform, revenue, cogs, salaries, rd, marketing, upkeep, interest, tax, profit, cash, cashFlow; }

    [Serializable] public class GameState
    {
        public int version = 1, seed, day, nextId = 1, focus, stage; public string company = "Nova Silicon";
        public float cash, brand = 3, rep = 50, marketing = 0, investorShare;
        public int labLevel = 1, officeLevel = 1; public float capacity = 6000; public float capacityQueued; public int capacityMonths;
        public float[] knowledge = new float[8], insight = new float[8], trend = new float[9], osBase = new float[1];
        public float[] pressure = new float[9];
        public List<Technology> techs = new List<Technology>();
        public List<ResearchProject> projects = new List<ResearchProject>();
        public List<ResearchLog> researchLog = new List<ResearchLog>();
        public List<Product> products = new List<Product>();
        public List<Employee> staff = new List<Employee>(), candidates = new List<Employee>();
        public List<Competitor> comps = new List<Competitor>();
        public List<Deal> deals = new List<Deal>();
        public List<LicenseDeal> licenses = new List<LicenseDeal>();
        public List<Partnership> partners = new List<Partnership>();
        public List<Loan> loans = new List<Loan>();
        public List<Modifier> mods = new List<Modifier>();
        public List<Report> history = new List<Report>();
        public List<string> log = new List<string>();
        public List<int> eventCooldown = new List<int>(); public int pendingEvent = -1, eventArg;
        public bool gameOver; public int negMonths; public float valuation;
        public NetState net = new NetState(); public List<Patent> patents = new List<Patent>(); public int goalMask; public float owner = 1f, growthBase, disruptSev; public int round, missYears, sourcing, disruptLeft; public string disruptName = ""; public int mode; public bool won; public List<Post> feed = new List<Post>(); public float sentiment; public AiCo me = new AiCo(); public AiWorld aiw = new AiWorld(); public List<AiFeature> features = new List<AiFeature>(); public List<AiSite> sites = new List<AiSite>();
    }

    public class Field { public string name, unit; public float min, max, def, step; public Field(string n, string u, float a, float b, float d, float s) { name = n; unit = u; min = a; max = b; def = d; step = s; } }

    public class CatDef
    {
        public string name, icon; public Field[] fields; public Domain[] domains; public Cat[] parts;
        public float priceRef, demand, capCost, devCost, devMonths, perfNorm;
    }

    public static class K
    {
        public static readonly string[] Dom = { "Fabrication", "Architecture", "Memory", "Display", "Power & Battery", "Thermal", "Optics", "Software & AI" };
        public static readonly string[] Par = { "Performance", "Efficiency", "Density", "Bandwidth", "Thermals", "Reliability" };
        public static readonly string[] ParHint = { "speed / throughput", "perf per watt", "smaller & cheaper", "I/O & memory throughput", "heat headroom", "yield & lifespan" };
        public static readonly string[] SegName = { "Budget", "Mainstream", "Premium", "Enthusiast" };
        public static readonly string[] DeptName = { "R&D", "Engineering", "Production", "Marketing" };
        public static readonly string[] AppName = { "Theoretical study", "Lab prototyping", "Reverse engineering", "Academic partnership", "Iterative refinement", "AI simulation" };
        public static readonly string[] AppHint = {
            "cheap, slow, builds knowledge, low variance", "costly, big gains, needs Lab Lv2+", "catch up to a rival's tech, cheap, legal risk",
            "more knowledge & skill, costs more, slower", "needs a base tech: safe, steady gains", "needs Software knowledge: faster, finds surprises" };
        public static readonly string[] Focus = { "Innovation Lab", "Mass Producer", "Premium Brand", "Component Supplier", "Ecosystem Builder" };
        public static readonly string[] FocusHint = {
            "Research costs -20%, gains +10%", "Unit costs -10%, factory +50%", "Brand grows 50% faster, prices tolerated",
            "Supply contracts pay +25%, more offers", "Own OS & parts boost devices (+15% ecosystem)" };
        public static readonly string[] Arch = { "Cost Leader", "Premium Brand", "Aggressive Innovator", "Research Pioneer", "Fast Follower" };
        public static readonly string[] Stage = { "Garage Startup", "Small Studio", "Rising Company", "Industry Player", "Global Tech Empire" };
        public static readonly float[] StageVal = { 0, 8e6f, 40e6f, 200e6f, 1e9f };
        public static readonly string[] CompNames = { "Nexora Systems", "Orbis Micro", "VantaTek", "HelioCore", "Quanta Dynamics", "Zenith Logic", "Axiom Devices" };
        public static readonly float[] SegFrac = { 0.35f, 0.40f, 0.18f, 0.07f };
        public static readonly float[] SegPerf = { 0.55f, 1f, 1.7f, 3.0f };
        public static readonly float[] SegPrice = { 0.5f, 1f, 1.9f, 3.2f };
        public static readonly float[] SegEl = { 2.2f, 1.4f, 0.8f, 0.5f };
        public static readonly float[] SegRel = { 70, 80, 88, 80 };
        // weights: perf, feat, eff, rel
        public static readonly float[][] SegW = { new[] { .2f, .1f, .15f, .15f }, new[] { .3f, .2f, .2f, .2f }, new[] { .4f, .3f, .15f, .25f }, new[] { .7f, .2f, .0f, .1f } };
        public static readonly Color[] DomCol = {
            new Color(.35f,.82f,.91f), new Color(.65f,.55f,.98f), new Color(.29f,.87f,.5f), new Color(.98f,.75f,.14f),
            new Color(.98f,.45f,.45f), new Color(.98f,.6f,.3f), new Color(.45f,.7f,.98f), new Color(.9f,.5f,.9f) };
    }

    public static class Defs
    {
        public static readonly CatDef[] C = new CatDef[9];
        static Field F(string n, string u, float a, float b, float d, float s) { return new Field(n, u, a, b, d, s); }
        static Defs()
        {
            C[0] = new CatDef { name = "CPU", icon = "CPU", priceRef = 150, demand = 800000, capCost = 1, devCost = 400000, devMonths = 8,
                domains = new[] { Domain.Fabrication, Domain.Architecture }, parts = new Cat[0],
                fields = new[] { F("Cores", "", 1, 32, 4, 1), F("Clock", "GHz", 1, 5.5f, 3f, .1f), F("Cache", "MB", 1, 128, 8, 1) } };
            C[1] = new CatDef { name = "GPU", icon = "GPU", priceRef = 300, demand = 300000, capCost = 2, devCost = 500000, devMonths = 9,
                domains = new[] { Domain.Fabrication, Domain.Architecture, Domain.Memory }, parts = new Cat[0],
                fields = new[] { F("Processing units", "", 4, 128, 16, 1), F("Clock", "GHz", .8f, 3f, 1.5f, .05f), F("VRAM", "GB", 2, 48, 6, 1), F("Memory bus", "bit", 64, 512, 128, 32) } };
            C[2] = new CatDef { name = "RAM", icon = "RAM", priceRef = 45, demand = 1200000, capCost = 1, devCost = 120000, devMonths = 4,
                domains = new[] { Domain.Memory }, parts = new Cat[0],
                fields = new[] { F("Capacity", "GB", 2, 128, 8, 2), F("Speed", "MT/s", 1600, 9600, 3200, 200) } };
            C[3] = new CatDef { name = "Storage", icon = "SSD", priceRef = 70, demand = 1000000, capCost = 1, devCost = 150000, devMonths = 4,
                domains = new[] { Domain.Memory }, parts = new Cat[0],
                fields = new[] { F("Capacity", "GB", 64, 8192, 512, 64), F("Read speed", "MB/s", 200, 14000, 3500, 100) } };
            C[4] = new CatDef { name = "Battery", icon = "BAT", priceRef = 25, demand = 600000, capCost = .5f, devCost = 100000, devMonths = 3,
                domains = new[] { Domain.Power }, parts = new Cat[0],
                fields = new[] { F("Capacity", "Wh", 8, 200, 50, 2), F("Charge rate", "W", 5, 240, 30, 5) } };
            C[5] = new CatDef { name = "Motherboard", icon = "MB", priceRef = 130, demand = 300000, capCost = 1.5f, devCost = 150000, devMonths = 4,
                domains = new[] { Domain.Power, Domain.Thermal }, parts = new Cat[0],
                fields = new[] { F("VRM phases", "", 4, 24, 8, 1), F("Memory channels", "", 1, 8, 2, 1), F("PCIe gen", "", 3, 6, 4, 1), F("PCB layers", "", 4, 12, 6, 2) } };
            C[6] = new CatDef { name = "Smartphone", icon = "PHN", priceRef = 450, demand = 6000000, capCost = 3, devCost = 600000, devMonths = 8,
                domains = new[] { Domain.Display, Domain.Optics }, parts = new[] { Cat.CPU, Cat.RAM, Cat.Storage, Cat.Battery, Cat.OS },
                fields = new[] { F("Screen", "in", 4.5f, 7.5f, 6.4f, .1f), F("Display grade", "", 1, 10, 4, 1), F("Camera", "MP", 8, 200, 48, 2), F("Sensor grade", "", 1, 10, 4, 1) } };
            C[7] = new CatDef { name = "Laptop", icon = "LTP", priceRef = 900, demand = 1500000, capCost = 6, devCost = 700000, devMonths = 9,
                domains = new[] { Domain.Display, Domain.Thermal }, parts = new[] { Cat.CPU, Cat.GPU, Cat.RAM, Cat.Storage, Cat.Battery, Cat.OS },
                fields = new[] { F("Screen", "in", 11, 18, 14, .5f), F("Display grade", "", 1, 10, 4, 1), F("Cooling grade", "", 1, 10, 4, 1) } };
            C[8] = new CatDef { name = "OS / Software", icon = "OS", priceRef = 25, demand = 3000000, capCost = 0, devCost = 800000, devMonths = 10,
                domains = new[] { Domain.Software }, parts = new Cat[0],
                fields = new[] { F("Features", "", 5, 100, 40, 1), F("Optimization", "", 5, 100, 40, 1), F("Security", "", 5, 100, 40, 1) } };
            foreach (var c in C) c.perfNorm = 100;
        }
        public static CatDef Of(int cat) { return C[cat]; }
        public static CatDef Of(Cat cat) { return C[(int)cat]; }
    }
}
