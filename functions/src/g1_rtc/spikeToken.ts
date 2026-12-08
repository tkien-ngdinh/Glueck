import { createLiveKitToken } from "./livekitToken";

/**
 * Local helper for the LiveKit connection spike. From functions/:
 *   npm run build
 *   node --env-file=.env lib/g1_rtc/spikeToken.js <room> <identity> [audio|video]
 */
function main(): void {
  const [room, identity, media = "video"] = process.argv.slice(2);
  const { LIVEKIT_URL, LIVEKIT_API_KEY, LIVEKIT_API_SECRET } = process.env;
  if (!room || !identity || !LIVEKIT_URL || !LIVEKIT_API_KEY || !LIVEKIT_API_SECRET) {
    console.error("Usage: spikeToken <room> <identity> [audio|video], with LIVEKIT_* set in functions/.env");
    process.exitCode = 1;
    return;
  }
  const token = createLiveKitToken({
    apiKey: LIVEKIT_API_KEY,
    apiSecret: LIVEKIT_API_SECRET,
    identity,
    room,
    video: media !== "audio",
  });
  console.log(JSON.stringify({ url: LIVEKIT_URL, token }, null, 2));
}

if (require.main === module) {
  main();
}
