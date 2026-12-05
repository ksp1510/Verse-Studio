/** Navigation groups from TDD §13. `phase` is the PRD roadmap phase that delivers the screen. */
export interface NavItem {
  label: string;
  href: string;
  phase: number;
  description: string;
}

export interface NavGroup {
  label: string;
  items: NavItem[];
}

export const navigation: NavGroup[] = [
  {
    label: "Companion",
    items: [
      { label: "Home", href: "/", phase: 4, description: "Talk with the companion, pick up recent work." },
      { label: "Conversations", href: "/companion", phase: 4, description: "Every conversation with the companion." },
    ],
  },
  {
    label: "Create",
    items: [
      { label: "Writing Studio", href: "/write", phase: 1, description: "Editor, autosave, versions and the AI panel." },
      { label: "Poetry Library", href: "/library", phase: 1, description: "Search, filters, status, tags and poem details." },
      { label: "Collections", href: "/collections", phase: 2, description: "Sections, ordered poems, manuscript preview and export." },
      { label: "Inspiration", href: "/inspiration", phase: 6, description: "Writing prompts drawn from your own poems." },
      { label: "Design Studio", href: "/design", phase: 7, description: "Poems as images to share, in your colours and signature." },
    ],
  },
  {
    label: "Publish",
    items: [
      { label: "Publishing Manager", href: "/publishing", phase: 8, description: "Instagram posts: image, caption, hashtags, approval and posting." },
      { label: "Content Calendar", href: "/calendar", phase: 8, description: "Your Instagram posts by date; plan one on any day." },
    ],
  },
  {
    label: "Discover",
    items: [
      { label: "Creative Insights", href: "/insights", phase: 9, description: "Your writing shown back to you: activity, rhythm, themes, collections, posts and what stands out." },
    ],
  },
  {
    label: "Settings",
    items: [
      { label: "Preferences", href: "/settings", phase: 4, description: "Appearance and, soon, the companion." },
      { label: "Memory", href: "/settings/memory", phase: 5, description: "Inspect, edit, exclude and delete creative memories." },
    ],
  },
];

export function findNavItem(href: string): NavItem | undefined {
  return navigation.flatMap((group) => group.items).find((item) => item.href === href);
}

function matches(itemHref: string, pathname: string): boolean {
  if (itemHref === "/") return pathname === "/";
  return pathname === itemHref || pathname.startsWith(`${itemHref}/`);
}

/** Whether a nav item is the current page; a more specific item (/settings/memory) wins over its parent. */
export function isActive(itemHref: string, pathname: string): boolean {
  if (!matches(itemHref, pathname)) return false;
  return !navigation.some(
    (group) => group.items.some((item) => item.href.length > itemHref.length && matches(item.href, pathname)),
  );
}
