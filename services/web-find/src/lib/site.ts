/** The product name shown in the header, the title and the PWA manifest. */
export const appName = () => process.env.NEXT_PUBLIC_APP_NAME || "Find Anything";
export const publicIndex = () => process.env.FIND_PUBLIC_INDEX === "1";
