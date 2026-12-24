// Other small models on the same runner, through transformers.js (ONNX Runtime): node other.mjs name images...
import { pipeline, AutoProcessor, AutoModelForVision2Seq, RawImage } from '@huggingface/transformers';
const [name, ...images] = process.argv.slice(2);
const base = process.memoryUsage().rss;
let run;
if (name === 'smolvlm-256m') {
  const id = 'HuggingFaceTB/SmolVLM-256M-Instruct';
  const processor = await AutoProcessor.from_pretrained(id);
  const model = await AutoModelForVision2Seq.from_pretrained(id, {
    dtype: { embed_tokens: 'int8', vision_encoder: 'int8', decoder_model_merged: 'int8' } });
  run = async (image) => {
    const text = processor.apply_chat_template([{ role: 'user', content: [{ type: 'image' },
      { type: 'text', text: 'Describe this image.' }] }], { add_generation_prompt: true });
    const inputs = await processor(text, [image], { do_image_splitting: false });
    const ids = await model.generate({ ...inputs, max_new_tokens: 80 });
    return processor.batch_decode(ids.slice(null, [inputs.input_ids.dims.at(-1), null]), { skip_special_tokens: true })[0];
  };
} else {
  const id = name === 'blip' ? 'Xenova/blip-image-captioning-base' : 'Xenova/vit-gpt2-image-captioning';
  const p = await pipeline('image-to-text', id, { dtype: 'q8' });
  run = async (image) => (await p(image, { max_new_tokens: 60 }))[0].generated_text;
}
for (const path of images) {
  const image = await RawImage.read(path);
  const t = Date.now();
  const text = await run(image);
  console.log(`BENCH   ${path.split('/').pop()} ${Date.now() - t} ms: ${text}`);
}
console.log(`BENCH peak +${Math.round(process.resourceUsage().maxRSS / 1024 - base / 1048576)} MB`);
