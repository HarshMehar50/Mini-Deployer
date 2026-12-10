import { zip } from 'fflate';

export interface PickedFile {
  path: string;
  file: File;
}

export interface PreparedArchive {
  blob: Blob;
  name: string;
  /** Number of files in the folder, when the archive was built in the browser. */
  fileCount: number | null;
}

const IGNORED = [/(^|\/)node_modules\//, /(^|\/)\.git\//, /(^|\/)\.DS_Store$/, /(^|\/)Thumbs\.db$/];

/** Reads every file from a drag-and-drop, descending into dropped folders. */
export async function filesFromDrop(items: DataTransferItemList): Promise<PickedFile[]> {
  const entries = Array.from(items)
    .filter((i) => i.kind === 'file')
    .map((i) => i.webkitGetAsEntry())
    .filter((e): e is FileSystemEntry => e !== null);
  const out: PickedFile[] = [];
  await Promise.all(entries.map((e) => walk(e, '', out)));
  return out;
}

async function walk(entry: FileSystemEntry, prefix: string, out: PickedFile[]): Promise<void> {
  if (entry.isFile) {
    const file = await new Promise<File>((res, rej) => (entry as FileSystemFileEntry).file(res, rej));
    out.push({ path: prefix + entry.name, file });
    return;
  }
  if (entry.isDirectory) {
    const reader = (entry as FileSystemDirectoryEntry).createReader();
    // readEntries returns results in batches; keep reading until it returns an empty array.
    for (;;) {
      const batch = await new Promise<FileSystemEntry[]>((res, rej) => reader.readEntries(res, rej));
      if (batch.length === 0) break;
      await Promise.all(batch.map((child) => walk(child, `${prefix}${entry.name}/`, out)));
    }
  }
}

/** Files from <input type="file" webkitdirectory>. */
export function filesFromFolderInput(list: FileList): PickedFile[] {
  return Array.from(list).map((file) => ({ path: file.webkitRelativePath || file.name, file }));
}

/**
 * Turns whatever the user picked into one zip:
 * a single .zip is used as-is, anything else (a folder, loose files) is zipped in the browser.
 */
export async function prepareArchive(files: PickedFile[]): Promise<PreparedArchive> {
  if (files.length === 1 && files[0].file.name.toLowerCase().endsWith('.zip')) {
    return { blob: files[0].file, name: files[0].file.name, fileCount: null };
  }
  const kept = files.filter((f) => !IGNORED.some((re) => re.test(f.path)));
  if (kept.length === 0) throw new Error('No files to deploy.');
  if (!kept.some((f) => f.path === 'index.html' || f.path.endsWith('/index.html'))) {
    throw new Error('No index.html found. Drop your build output folder (dist/ or build/), not the source folder.');
  }

  const data: Record<string, Uint8Array> = {};
  for (const f of kept) data[f.path] = new Uint8Array(await f.file.arrayBuffer());

  const zipped = await new Promise<Uint8Array>((res, rej) =>
    zip(data, { level: 6 }, (err, out) => (err ? rej(err) : res(out))),
  );
  const top = kept[0].path.includes('/') ? kept[0].path.split('/')[0] : 'site';
  return {
    blob: new Blob([zipped as Uint8Array<ArrayBuffer>], { type: 'application/zip' }),
    name: `${top}.zip`,
    fileCount: kept.length,
  };
}
