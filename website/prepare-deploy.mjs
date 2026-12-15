import { cp, mkdir } from "node:fs/promises";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const website = dirname(fileURLToPath(import.meta.url));
const output = join(website, "public");
await mkdir(output, { recursive: true });
for (const item of ["index.html", "style.css", "app.js", "config.js", "logo.svg", "fonts"]) {
  await cp(join(website, item), join(output, item), { recursive: true });
}
